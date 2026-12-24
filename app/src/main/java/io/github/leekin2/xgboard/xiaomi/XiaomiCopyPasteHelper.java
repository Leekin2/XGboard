package io.github.leekin2.xgboard.xiaomi;

import android.app.KeyguardManager;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.os.SystemClock;
import android.os.UserManager;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;
import java.util.function.Consumer;

/**
 * Smart copy/paste state machine for the dual-state Copy/Paste bar button and
 * safe InputConnection helpers for selection copy/cut/clear operations across apps
 * (including Chrome/WebView, WhatsApp, Telegram, and Instagram).
 */
final class XiaomiCopyPasteHelper {
    private static final String PREFS = "xgboard_copypaste_state";
    private static final String KEY_PENDING = "pending";
    private static final int MAX_FALLBACK_CHARS = 16384;
    private static final int MAX_PERSIST_CHARS = 32768;
    private static final long INTERNAL_WRITE_GRACE_MS = 1500L;

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private static ClipboardManager sClipboard;
    private static Context sAppContext;
    private static String sFieldKey;
    private static long sLastCheckMs;
    private static int sLastCursor = -1;
    private static int sLastLength = -1;
    private static boolean sLoaded;
    private static volatile String sPendingText;
    private static volatile int sClipChangeSeq;
    private static volatile int sPendingClipSeq;
    private static volatile String sLastInternalClipText;
    private static volatile long sLastInternalClipMs;
    private static Runnable sPendingCopyCutTask;
    private static Runnable sPendingCopyViaAppTask;

    private XiaomiCopyPasteHelper() { }

    static boolean isPasteMode(Context context) {
        load(context);
        String pending = sPendingText;
        if (pending == null) return false;
        if (isKeyguardLocked(context)) return false;
        if (sClipChangeSeq != sPendingClipSeq) {
            String cur = clipText(context);
            if (cur == null || !cur.equals(pending)) {
                reset();
                return false;
            }
            sPendingClipSeq = sClipChangeSeq;
        }
        return true;
    }

    static void reset() {
        sPendingText = null;
        sPendingClipSeq = sClipChangeSeq;
        sLastLength = -1;
        sLastCursor = -1;
        save(null);
    }

    static void tap(InputMethodService ims) {
        load(ims);
        if (ims == null) return;
        if (isKeyguardLocked(ims) || isPasswordField(ims)) return;
        InputConnection ic = ims.getCurrentInputConnection();
        if (ic == null) return;

        String pending = sPendingText;
        if (pending != null && sClipChangeSeq != sPendingClipSeq) {
            String curClip = clipText(ims);
            if (curClip == null || !curClip.equals(pending)) {
                reset();
                pending = null;
            } else {
                sPendingClipSeq = sClipChangeSeq;
            }
        }

        if (pending == null) {
            CharSequence selected = getSelectedText(ic);
            if (selected == null || selected.length() == 0) {
                copyViaApp(ims, ic);
                return;
            }
            String text = selected.toString();
            ClipboardManager cm = ensureClipboard(ims);
            if (cm == null) return;
            sLastInternalClipText = text;
            sLastInternalClipMs = SystemClock.uptimeMillis();
            boolean copied;
            try {
                cm.setPrimaryClip(ClipData.newPlainText("", text));
                copied = true;
            } catch (Throwable ignored) {
                sLastInternalClipText = null;
                copied = false;
            }
            if (!copied) return;
            sPendingText = text;
            sPendingClipSeq = sClipChangeSeq;
            save(text);
            collapseSelection(ic);
            recordBaseline(ims, ic);
            return;
        }

        boolean pasted = false;
        try {
            CharSequence sel = getSelectedText(ic);
            if (sel == null || sel.length() == 0) {
                try { ic.finishComposingText(); } catch (Throwable ignored) { }
            }
            pasted = ic.commitText(pending, 1);
        } catch (Throwable ignored) {
            pasted = false;
        }
        if (!pasted) {
            String curClip = clipText(ims);
            if (pending.equals(curClip)) {
                try {
                    pasted = ic.performContextMenuAction(android.R.id.paste);
                } catch (Throwable ignored) {
                    pasted = false;
                }
            }
        }
        reset();
    }

    static void copyOrCut(
            InputMethodService ims,
            InputConnection ic,
            boolean cut,
            Consumer<InputConnection> onFallback) {
        if (ims == null || ic == null) return;
        if (isKeyguardLocked(ims) || isPasswordField(ims)) return;
        load(ims);
        ClipboardManager cm = ensureClipboard(ims);
        cancelPendingCopyCut();
        CharSequence selected = getSelectedText(ic);
        if (selected != null && selected.length() > 0) {
            if (cm == null) return;
            try {
                cm.setPrimaryClip(ClipData.newPlainText("", selected.toString()));
            } catch (Throwable ignored) {
                return;
            }
            try {
                if (cut) {
                    ic.commitText("", 1);
                } else {
                    collapseSelection(ic);
                }
            } catch (Throwable ignored) { }
            return;
        }
        int seqBefore = sClipChangeSeq;
        String before = clipText(ims);
        String expectedField = fieldKey(ims);
        int menuAction = cut ? android.R.id.cut : android.R.id.copy;
        boolean handled;
        try {
            handled = ic.performContextMenuAction(menuAction);
        } catch (Throwable ignored) {
            handled = false;
        }
        if (!handled) {
            if (onFallback != null) onFallback.accept(ic);
            return;
        }
        Runnable task = () -> {
            sPendingCopyCutTask = null;
            if (!ims.isInputViewShown() || isKeyguardLocked(ims) || isPasswordField(ims)) {
                return;
            }
            InputConnection curIc = ims.getCurrentInputConnection();
            if (curIc == null || !expectedField.equals(fieldKey(ims))) {
                return;
            }
            boolean clipUpdated = (sClipChangeSeq != seqBefore);
            String after = clipText(ims);
            if (!clipUpdated && (after == null || after.isEmpty() || after.equals(before))) {
                if (onFallback != null) onFallback.accept(curIc);
            } else if (!cut) {
                collapseSelection(curIc);
            }
        };
        sPendingCopyCutTask = task;
        MAIN_HANDLER.postDelayed(task, 250L);
    }

    private static void cancelPendingCopyCut() {
        Runnable prev = sPendingCopyCutTask;
        if (prev != null) {
            sPendingCopyCutTask = null;
            MAIN_HANDLER.removeCallbacks(prev);
        }
    }

    private static void cancelPendingCopyViaApp() {
        Runnable prev = sPendingCopyViaAppTask;
        if (prev != null) {
            sPendingCopyViaAppTask = null;
            MAIN_HANDLER.removeCallbacks(prev);
        }
    }

    static void check(InputMethodService ims) {
        if (ims == null) return;
        load(ims);
        String pending = sPendingText;
        if (pending == null) return;
        if (sClipChangeSeq != sPendingClipSeq) {
            String curClip = clipText(ims);
            if (curClip == null || !curClip.equals(pending)) {
                reset();
                return;
            }
            sPendingClipSeq = sClipChangeSeq;
        }
        long now = SystemClock.uptimeMillis();
        if (now - sLastCheckMs < 350L) return;
        sLastCheckMs = now;

        InputConnection ic = ims.getCurrentInputConnection();
        if (ic == null) return;
        int[] state = readFieldState(ic);
        if (state == null) return;

        String currentField = fieldKey(ims);
        if (!currentField.equals(sFieldKey) || sLastLength < 0 || sLastCursor < 0) {
            sFieldKey = currentField;
            sLastLength = state[0];
            sLastCursor = state[1];
            return;
        }
        int len = pending.length();
        if (state[0] - sLastLength >= len && state[1] - sLastCursor >= len) {
            try {
                CharSequence before = ic.getTextBeforeCursor(len, 0);
                if (before != null && before.toString().equals(pending)) {
                    reset();
                    return;
                }
            } catch (Throwable ignored) { }
        }
        sLastLength = state[0];
        sLastCursor = state[1];
    }

    static int fieldLength(InputConnection ic) {
        if (ic == null) return -1;
        try {
            ExtractedText et = ic.getExtractedText(new ExtractedTextRequest(), 0);
            if (et != null && et.text != null) {
                return et.text.length() + Math.max(0, et.startOffset);
            }
            CharSequence before = ic.getTextBeforeCursor(MAX_FALLBACK_CHARS, 0);
            CharSequence selected = ic.getSelectedText(0);
            CharSequence after = ic.getTextAfterCursor(MAX_FALLBACK_CHARS, 0);
            int bl = before == null ? 0 : before.length();
            int sl = selected == null ? 0 : selected.length();
            int al = after == null ? 0 : after.length();
            return bl + sl + al;
        } catch (Throwable ignored) {
            return -1;
        }
    }

    static CharSequence readFullTextFallback(InputConnection ic) {
        if (ic == null) return null;
        try {
            ExtractedText et = ic.getExtractedText(new ExtractedTextRequest(), 0);
            if (et != null && et.text != null && et.text.length() > 0 && et.startOffset == 0) {
                return et.text;
            }
            CharSequence before = ic.getTextBeforeCursor(MAX_FALLBACK_CHARS, 0);
            CharSequence selected = ic.getSelectedText(0);
            CharSequence after = ic.getTextAfterCursor(MAX_FALLBACK_CHARS, 0);
            StringBuilder sb = new StringBuilder();
            if (before != null) sb.append(before);
            if (selected != null) sb.append(selected);
            if (after != null) sb.append(after);
            return sb.length() > 0 ? sb.toString() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    static CharSequence getSelectedText(InputConnection ic) {
        if (ic == null) return null;
        try {
            CharSequence selected = ic.getSelectedText(0);
            if (selected != null && selected.length() > 0) return selected;
        } catch (Throwable ignored) { }
        try {
            ExtractedText et = ic.getExtractedText(new ExtractedTextRequest(), 0);
            if (et != null && et.text != null) {
                int start = Math.min(et.selectionStart, et.selectionEnd);
                int end = Math.max(et.selectionStart, et.selectionEnd);
                if (start >= 0 && end <= et.text.length() && start != end) {
                    return et.text.subSequence(start, end);
                }
            }
        } catch (Throwable ignored) { }
        return null;
    }

    static String clipText(Context context) {
        if (context == null) return null;
        try {
            ClipboardManager cm = context.getSystemService(ClipboardManager.class);
            ClipData clip = cm != null ? cm.getPrimaryClip() : null;
            if (clip != null && clip.getItemCount() > 0) {
                CharSequence text = clip.getItemAt(0).getText();
                if (text != null) return text.toString();
            }
        } catch (Throwable ignored) { }
        return null;
    }

    private static void copyViaApp(InputMethodService ims, InputConnection ic) {
        if (ims == null || ic == null || isKeyguardLocked(ims) || isPasswordField(ims)) return;
        ensureClipboard(ims);
        cancelPendingCopyViaApp();
        int seqBefore = sClipChangeSeq;
        String before = clipText(ims);
        String expectedField = fieldKey(ims);
        boolean ok;
        try {
            ok = ic.performContextMenuAction(android.R.id.copy);
        } catch (Throwable ignored) {
            ok = false;
        }
        if (!ok) return;
        Runnable task = () -> {
            sPendingCopyViaAppTask = null;
            if (!ims.isInputViewShown() || isKeyguardLocked(ims) || isPasswordField(ims)) {
                return;
            }
            InputConnection curIc = ims.getCurrentInputConnection();
            if (curIc == null || !expectedField.equals(fieldKey(ims))) {
                return;
            }
            boolean clipUpdated = (sClipChangeSeq != seqBefore);
            String after = clipText(ims);
            if (after == null || after.isEmpty()) return;
            if (!clipUpdated && after.equals(before)) return;
            sPendingText = after;
            sPendingClipSeq = sClipChangeSeq;
            save(isSensitivePrimaryClip(ims) ? null : after);
            collapseSelection(curIc);
            recordBaseline(ims, curIc);
        };
        sPendingCopyViaAppTask = task;
        MAIN_HANDLER.postDelayed(task, 250L);
    }

    private static void collapseSelection(InputConnection ic) {
        if (ic == null) return;
        try {
            ExtractedText et = ic.getExtractedText(new ExtractedTextRequest(), 0);
            if (et != null && et.selectionStart != et.selectionEnd) {
                int pos = Math.max(0, et.startOffset) + Math.max(et.selectionStart, et.selectionEnd);
                ic.setSelection(pos, pos);
                return;
            }
            // Fallback for Chrome/WebView where getExtractedText returns null.
            CharSequence sel = ic.getSelectedText(0);
            if (sel != null && sel.length() > 0) {
                CharSequence before = ic.getTextBeforeCursor(MAX_FALLBACK_CHARS, 0);
                if (before != null && before.length() >= MAX_FALLBACK_CHARS) {
                    return;
                }
                int end = (before != null ? before.length() : 0) + sel.length();
                ic.setSelection(end, end);
            }
        } catch (Throwable ignored) { }
    }

    private static boolean isUserUnlocked(Context context) {
        if (context == null) return false;
        try {
            UserManager um = context.getSystemService(UserManager.class);
            return um != null && um.isUserUnlocked();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isKeyguardLocked(Context context) {
        if (context == null) return false;
        try {
            KeyguardManager km = context.getSystemService(KeyguardManager.class);
            return km != null && km.isKeyguardLocked();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isPasswordField(InputMethodService ims) {
        if (ims == null) return false;
        EditorInfo info = ims.getCurrentInputEditorInfo();
        if (info == null) return false;
        int inputClass = info.inputType & InputType.TYPE_MASK_CLASS;
        int variation = info.inputType & InputType.TYPE_MASK_VARIATION;
        if (inputClass == InputType.TYPE_CLASS_TEXT) {
            return variation == InputType.TYPE_TEXT_VARIATION_PASSWORD
                    || variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD;
        }
        return inputClass == InputType.TYPE_CLASS_NUMBER
                && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD;
    }

    private static boolean isSensitivePrimaryClip(Context context) {
        if (context == null) return false;
        try {
            ClipboardManager cm = context.getSystemService(ClipboardManager.class);
            ClipDescription desc = cm != null ? cm.getPrimaryClipDescription() : null;
            PersistableBundle extras = desc != null ? desc.getExtras() : null;
            return extras != null && extras.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static Context credentialAppContext(Context context) {
        if (context == null) return null;
        Context app = context.getApplicationContext();
        Context base = app != null ? app : context;
        try {
            if (base.isDeviceProtectedStorage()) {
                XiaomiEngineConfig.ensureHiddenApi();
                Object ce = XiaomiEngineConfig.callMethod(base, "createCredentialProtectedStorageContext");
                if (ce instanceof Context c) return c;
            }
        } catch (Throwable ignored) { }
        return base;
    }

    private static void load(Context context) {
        if (context == null) return;
        Context app = context.getApplicationContext();
        Context safeApp = app != null ? app : context;
        if (sAppContext == null) {
            sAppContext = safeApp;
        }
        ensureClipboard(safeApp);
        if (sLoaded || !isUserUnlocked(safeApp)) return;
        Context ce = credentialAppContext(safeApp);
        if (ce == null) return;
        try {
            String stored = ce.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getString(KEY_PENDING, null);
            sAppContext = ce;
            sLoaded = true;
            if (stored != null) {
                String current = clipText(ce);
                if (current == null || !current.equals(stored)) {
                    sPendingText = stored;
                    reset();
                } else {
                    sPendingText = stored;
                    sPendingClipSeq = sClipChangeSeq;
                }
            }
        } catch (Throwable ignored) { }
    }

    private static void save(String value) {
        Context ctx = sAppContext;
        if (ctx == null || !isUserUnlocked(ctx)) return;
        String persist = value;
        if (persist != null && (persist.length() > MAX_PERSIST_CHARS || isSensitivePrimaryClip(ctx))) {
            persist = null;
        }
        Context ce = credentialAppContext(ctx);
        if (ce == null) return;
        try {
            ce.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_PENDING, persist)
                    .apply();
        } catch (Throwable ignored) { }
    }

    private static ClipboardManager ensureClipboard(Context context) {
        if (sClipboard == null && context != null) {
            Context app = context.getApplicationContext();
            final Context safeCtx = app != null ? app : context;
            try {
                ClipboardManager cm = safeCtx.getSystemService(ClipboardManager.class);
                if (cm != null) {
                    cm.addPrimaryClipChangedListener(() -> {
                        sClipChangeSeq++;
                        String pending = sPendingText;
                        if (pending == null) return;
                        String lastInternal = sLastInternalClipText;
                        if (lastInternal != null
                                && (SystemClock.uptimeMillis() - sLastInternalClipMs) < INTERNAL_WRITE_GRACE_MS
                                && lastInternal.equals(pending)) {
                            sLastInternalClipText = null;
                            sPendingClipSeq = sClipChangeSeq;
                            return;
                        }
                        InputMethodService ims = XiaomiSlotActions.currentIms();
                        if (ims == null || !ims.isInputViewShown()) {
                            // Leave sPendingClipSeq stale so check()/tap()/isPasteMode() will
                            // validate against the new clipboard as soon as the keyboard reopens.
                            return;
                        }
                        Context ctx = sAppContext != null ? sAppContext : safeCtx;
                        String clip = clipText(ctx);
                        if (clip == null || !clip.equals(pending)) {
                            reset();
                        } else {
                            sPendingClipSeq = sClipChangeSeq;
                        }
                    });
                    sClipboard = cm;
                }
            } catch (Throwable ignored) { }
        }
        return sClipboard;
    }

    private static void recordBaseline(InputMethodService ims, InputConnection ic) {
        int[] state = readFieldState(ic);
        sFieldKey = fieldKey(ims);
        sLastLength = state != null ? state[0] : -1;
        sLastCursor = state != null ? state[1] : -1;
    }

    private static String fieldKey(InputMethodService ims) {
        if (ims == null) return "";
        EditorInfo info = ims.getCurrentInputEditorInfo();
        if (info == null) return "";
        return info.packageName + "/" + info.fieldId + "/" + info.inputType;
    }

    private static int[] readFieldState(InputConnection ic) {
        if (ic == null) return null;
        try {
            ExtractedText et = ic.getExtractedText(new ExtractedTextRequest(), 0);
            if (et != null && et.text != null && et.selectionEnd >= 0) {
                int base = Math.max(0, et.startOffset);
                return new int[]{et.text.length() + base, base + Math.max(et.selectionStart, et.selectionEnd)};
            }
        } catch (Throwable ignored) { }
        return null;
    }
}
