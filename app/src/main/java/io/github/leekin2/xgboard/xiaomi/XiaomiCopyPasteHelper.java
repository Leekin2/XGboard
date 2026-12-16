package io.github.leekin2.xgboard.xiaomi;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;

/**
 * Smart copy/paste state machine for the dual-state Copy/Paste bar button and
 * safe InputConnection helpers for selection copy/cut/clear operations across apps
 * (including Chrome/WebView, WhatsApp, Telegram, and Instagram).
 */
final class XiaomiCopyPasteHelper {
    private static final String PREFS = "xgboard_copypaste_state";
    private static final String KEY_PENDING = "pending";
    private static final int MAX_FALLBACK_CHARS = 16384;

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
    private static volatile boolean sWritingInternalClip;

    private XiaomiCopyPasteHelper() { }

    static boolean isPasteMode(Context context) {
        load(context);
        return sPendingText != null;
    }

    static void reset() {
        sPendingText = null;
        sLastLength = -1;
        sLastCursor = -1;
        save(null);
    }

    static void tap(InputMethodService ims) {
        load(ims);
        if (ims == null) return;
        InputConnection ic = ims.getCurrentInputConnection();
        if (ic == null) return;

        String pending = sPendingText;
        if (pending == null) {
            CharSequence selected = getSelectedText(ic);
            if (selected == null || selected.length() == 0) {
                copyViaApp(ims, ic);
                return;
            }
            String text = selected.toString();
            ClipboardManager cm = ensureClipboard(ims);
            if (cm == null) return;
            sPendingText = text;
            save(text);
            sWritingInternalClip = true;
            try {
                cm.setPrimaryClip(ClipData.newPlainText("", text));
            } catch (Throwable ignored) {
            } finally {
                sWritingInternalClip = false;
            }
            collapseSelection(ic);
            recordBaseline(ims, ic);
            return;
        }
        try {
            boolean ok = ic.commitText(pending, 1);
            if (ok) {
                reset();
            }
        } catch (Throwable ignored) { }
    }

    static void copyOrCut(InputMethodService ims, InputConnection ic, boolean cut, Runnable onFallback) {
        if (ims == null || ic == null) return;
        load(ims);
        CharSequence selected = getSelectedText(ic);
        if (selected != null && selected.length() > 0) {
            try {
                ClipboardManager cm = ims.getSystemService(ClipboardManager.class);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("", selected.toString()));
                }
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
            if (onFallback != null) onFallback.run();
            return;
        }
        MAIN_HANDLER.postDelayed(() -> {
            InputConnection curIc = ims.getCurrentInputConnection();
            if (curIc == null || !expectedField.equals(fieldKey(ims))) {
                return;
            }
            boolean clipUpdated = (sClipChangeSeq != seqBefore);
            String after = clipText(ims);
            if (!clipUpdated && (after == null || after.isEmpty() || after.equals(before))) {
                if (onFallback != null) onFallback.run();
            } else if (!cut) {
                collapseSelection(curIc);
            }
        }, 250L);
    }

    static void check(InputMethodService ims) {
        if (ims == null) return;
        load(ims);
        String pending = sPendingText;
        if (pending == null) return;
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
            if (et != null && et.text != null && et.text.length() > 0) {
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
        MAIN_HANDLER.postDelayed(() -> {
            InputConnection curIc = ims.getCurrentInputConnection();
            if (curIc == null || !expectedField.equals(fieldKey(ims))) {
                return;
            }
            boolean clipUpdated = (sClipChangeSeq != seqBefore);
            String after = clipText(ims);
            if (after == null || after.isEmpty()) return;
            if (!clipUpdated && after.equals(before)) return;
            sPendingText = after;
            save(after);
            collapseSelection(curIc);
            recordBaseline(ims, curIc);
        }, 250L);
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
                int end = (before != null ? before.length() : 0) + sel.length();
                ic.setSelection(end, end);
            }
        } catch (Throwable ignored) { }
    }

    private static void load(Context context) {
        if (sLoaded || context == null) return;
        sLoaded = true;
        Context app = context.getApplicationContext();
        sAppContext = app != null ? app : context;
        ensureClipboard(sAppContext);
        try {
            String stored = sAppContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getString(KEY_PENDING, null);
            if (stored != null) {
                String current = clipText(sAppContext);
                if (current == null || current.equals(stored)) {
                    sPendingText = stored;
                } else {
                    sPendingText = stored;
                    reset();
                }
            }
        } catch (Throwable ignored) { }
    }

    private static void save(String value) {
        Context ctx = sAppContext;
        if (ctx == null) return;
        try {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_PENDING, value)
                    .apply();
        } catch (Throwable ignored) { }
    }

    private static ClipboardManager ensureClipboard(Context context) {
        if (sClipboard == null && context != null) {
            try {
                sClipboard = context.getSystemService(ClipboardManager.class);
                if (sClipboard != null) {
                    sClipboard.addPrimaryClipChangedListener(() -> {
                        sClipChangeSeq++;
                        if (sWritingInternalClip) return;
                        // Avoid background clipboard reads when not actively in pending-paste state.
                        String pending = sPendingText;
                        if (pending == null) return;
                        InputMethodService ims = XiaomiSlotActions.currentIms();
                        if (ims == null || !ims.isInputViewShown()) return;
                        Context ctx = sAppContext != null ? sAppContext : context;
                        String clip = clipText(ctx);
                        if (clip != null && !clip.equals(pending)) {
                            reset();
                        }
                    });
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
