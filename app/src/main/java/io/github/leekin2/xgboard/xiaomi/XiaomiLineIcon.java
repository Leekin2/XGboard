package io.github.leekin2.xgboard.xiaomi;

import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/**
 * Resolution-independent 24x24 stroke/line vector drawable used for bar slots,
 * grid picker tiles, and radial arc menu items.
 */
final class XiaomiLineIcon extends Drawable {
    static final int COLLAPSE = 0;
    static final int CLIPBOARD = 1;
    static final int PHRASES = 2;
    static final int GLOBE = 3;
    static final int PIN = 4;
    static final int CLOSE = 5;
    static final int PLUS = 6;
    static final int TRASH = 7;
    static final int KEYBOARD = 8;
    static final int CARDS = 9;
    static final int SELECT_ALL = 10;
    static final int CHECK = 11;
    static final int LINK = 12;
    static final int BACK = 13;
    static final int BRUSH = 14;
    static final int MIC = 15;
    static final int UNDO = 16;
    static final int REDO = 17;
    static final int COPY = 18;
    static final int CUT = 19;
    static final int TO_START = 20;
    static final int TO_END = 21;
    static final int CLEAR_TEXT = 22;
    static final int PENCIL = 23;
    static final int EMOJI = 24;
    static final int TRANSLATE = 25;

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mPath = new Path();
    private final Path mDots = new Path();
    private final RectF mTmp = new RectF();
    private final RectF mArc = new RectF();
    private int mType;
    private int mPathType = -1;
    private int mSize = -1;
    private int mBaseColor;
    private int mActiveColor;
    private int mAlpha = 255;
    private ColorStateList mTint;

    XiaomiLineIcon(int type, int color) {
        mType = type;
        mBaseColor = color;
        mActiveColor = color;
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setStrokeCap(Paint.Cap.ROUND);
        mPaint.setStrokeJoin(Paint.Join.ROUND);
        mPaint.setColor(color);
    }

    void setType(int type) {
        if (mType != type) {
            mType = type;
            invalidateSelf();
        }
    }

    void setColor(int color) {
        if (mTint != null || mBaseColor != color || mActiveColor != color) {
            mTint = null;
            mBaseColor = color;
            mActiveColor = color;
            applyEffectiveColor();
            invalidateSelf();
        }
    }

    XiaomiLineIcon size(int px) {
        mSize = px;
        return this;
    }

    @Override
    public int getIntrinsicWidth() {
        return mSize;
    }

    @Override
    public int getIntrinsicHeight() {
        return mSize;
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    @Override
    public int getAlpha() {
        return mAlpha;
    }

    @Override
    public void setAlpha(int alpha) {
        int clamped = Math.max(0, Math.min(255, alpha));
        if (mAlpha != clamped) {
            mAlpha = clamped;
            applyEffectiveColor();
            invalidateSelf();
        }
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        mPaint.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    public void setTintList(ColorStateList tint) {
        mTint = tint;
        applyTint();
    }

    @Override
    public boolean isStateful() {
        return mTint != null && mTint.isStateful();
    }

    @Override
    protected boolean onStateChange(int[] state) {
        return applyTint();
    }

    private void applyEffectiveColor() {
        int baseA = (mActiveColor >>> 24) & 0xFF;
        int effA = (baseA * mAlpha + 127) / 255;
        mPaint.setColor((mActiveColor & 0x00FFFFFF) | (effA << 24));
    }

    private boolean applyTint() {
        int next = mTint != null
                ? mTint.getColorForState(getState(), mTint.getDefaultColor())
                : mBaseColor;
        if (next == mActiveColor) return false;
        mActiveColor = next;
        applyEffectiveColor();
        invalidateSelf();
        return true;
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (b.width() <= 0 || b.height() <= 0) return;
        float scale = Math.min(b.width(), b.height()) / 24.0f;
        float box = 24.0f * scale;
        canvas.save();
        canvas.translate(b.left + ((b.width() - box) / 2.0f), b.top + ((b.height() - box) / 2.0f));
        canvas.scale(scale, scale);
        if (mPathType != mType) {
            buildPaths();
            mPathType = mType;
        }
        // The color is slightly translucent, so all strokes are drawn as one path. Drawn one by one,
        // every crossing would show up as a darker spot.
        mPaint.setStrokeWidth(1.8f);
        if (!mDots.isEmpty()) {
            mPaint.setStyle(Paint.Style.FILL);
            canvas.drawPath(mDots, mPaint);
        }
        mPaint.setStyle(Paint.Style.STROKE);
        canvas.drawPath(mPath, mPaint);
        canvas.restore();
    }

    private void buildPaths() {
        mPath.reset();
        mDots.reset();
        switch (mType) {
            case COLLAPSE:
                mPath.moveTo(6.0f, 9.5f);
                mPath.lineTo(12.0f, 15.5f);
                mPath.lineTo(18.0f, 9.5f);
                break;
            case CLIPBOARD:
                mTmp.set(5.5f, 4.5f, 18.5f, 21.0f);
                addRoundedRect(mTmp, 3.0f);
                mTmp.set(9.0f, 2.5f, 15.0f, 6.5f);
                addRoundedRect(mTmp, 1.5f);
                addLine(9.0f, 11.5f, 15.0f, 11.5f);
                addLine(9.0f, 15.5f, 13.0f, 15.5f);
                break;
            case PHRASES:
                mPath.moveTo(7.0f, 4.5f);
                mPath.lineTo(17.0f, 4.5f);
                mPath.quadTo(20.5f, 4.5f, 20.5f, 8.0f);
                mPath.lineTo(20.5f, 13.0f);
                mPath.quadTo(20.5f, 16.5f, 17.0f, 16.5f);
                mPath.lineTo(11.0f, 16.5f);
                mPath.lineTo(7.0f, 20.0f);
                mPath.lineTo(7.0f, 16.5f);
                mPath.quadTo(3.5f, 16.5f, 3.5f, 13.0f);
                mPath.lineTo(3.5f, 8.0f);
                mPath.quadTo(3.5f, 4.5f, 7.0f, 4.5f);
                mPath.close();
                addLine(8.0f, 9.0f, 16.0f, 9.0f);
                addLine(8.0f, 12.5f, 13.0f, 12.5f);
                break;
            case GLOBE:
                mPath.addCircle(12.0f, 12.0f, 8.5f, Path.Direction.CW);
                mTmp.set(8.3f, 3.5f, 15.7f, 20.5f);
                mPath.addOval(mTmp, Path.Direction.CW);
                addLine(3.5f, 12.0f, 20.5f, 12.0f);
                break;
            case PIN:
                mDots.addCircle(12.0f, 9.0f, 4.5f, Path.Direction.CW);
                mTmp.set(11.1f, 12.1f, 12.9f, 20.9f);
                mDots.addRoundRect(mTmp, 0.9f, 0.9f, Path.Direction.CW);
                break;
            case CLOSE:
                addLine(7.0f, 7.0f, 17.0f, 17.0f);
                addLine(17.0f, 7.0f, 7.0f, 17.0f);
                break;
            case PLUS:
                addLine(12.0f, 6.0f, 12.0f, 18.0f);
                addLine(6.0f, 12.0f, 18.0f, 12.0f);
                break;
            case TRASH:
                addLine(5.0f, 7.0f, 19.0f, 7.0f);
                mPath.moveTo(7.0f, 7.0f);
                mPath.lineTo(8.0f, 20.0f);
                mPath.lineTo(16.0f, 20.0f);
                mPath.lineTo(17.0f, 7.0f);
                addLine(10.0f, 4.0f, 14.0f, 4.0f);
                break;
            case KEYBOARD:
                mTmp.set(2.75f, 5.25f, 21.25f, 18.75f);
                addRoundedRect(mTmp, 3.0f);
                for (int i = 0; i < 4; i++) {
                    float left = 6.2f + (i * 3.5f);
                    float right = 7.8f + (i * 3.5f);
                    mDots.addRect(left, 8.4f, right, 10.0f, Path.Direction.CW);
                    mDots.addRect(left, 11.4f, right, 13.0f, Path.Direction.CW);
                }
                addLine(8.5f, 15.6f, 15.5f, 15.6f);
                break;
            case CARDS:
                mPath.moveTo(4.0f, 14.5f);
                mPath.lineTo(4.0f, 6.0f);
                mPath.quadTo(4.0f, 3.5f, 6.5f, 3.5f);
                mPath.lineTo(14.5f, 3.5f);
                mPath.quadTo(17.0f, 3.5f, 17.0f, 6.0f);
                mTmp.set(7.5f, 7.5f, 20.5f, 21.0f);
                addRoundedRect(mTmp, 2.5f);
                addLine(10.5f, 12.5f, 17.5f, 12.5f);
                addLine(10.5f, 16.0f, 17.5f, 16.0f);
                break;
            case SELECT_ALL:
                for (int i = 0; i <= 4; i++) {
                    float pos = (i * 3.25f) + 5.5f;
                    mDots.addCircle(pos, 5.5f, 1.1f, Path.Direction.CW);
                    mDots.addCircle(pos, 18.5f, 1.1f, Path.Direction.CW);
                    if (i > 0 && i < 4) {
                        mDots.addCircle(5.5f, pos, 1.1f, Path.Direction.CW);
                        mDots.addCircle(18.5f, pos, 1.1f, Path.Direction.CW);
                    }
                }
                mTmp.set(9.25f, 9.25f, 14.75f, 14.75f);
                addRoundedRect(mTmp, 1.3f);
                break;
            case CHECK:
                mPath.moveTo(5.0f, 12.5f);
                mPath.lineTo(10.0f, 17.0f);
                mPath.lineTo(19.0f, 7.5f);
                break;
            case LINK:
                mPath.moveTo(10.5f, 7.5f);
                mPath.lineTo(7.5f, 7.5f);
                mTmp.set(3.0f, 7.5f, 12.0f, 16.5f);
                mPath.arcTo(mTmp, 270.0f, -180.0f, false);
                mPath.lineTo(10.5f, 16.5f);
                mPath.moveTo(13.5f, 7.5f);
                mPath.lineTo(16.5f, 7.5f);
                mTmp.set(12.0f, 7.5f, 21.0f, 16.5f);
                mPath.arcTo(mTmp, 270.0f, 180.0f, false);
                mPath.lineTo(13.5f, 16.5f);
                addLine(8.5f, 12.0f, 15.5f, 12.0f);
                break;
            case BACK:
                mPath.moveTo(14.5f, 5.5f);
                mPath.lineTo(8.0f, 12.0f);
                mPath.lineTo(14.5f, 18.5f);
                break;
            case BRUSH:
                mTmp.set(10.5f, 2.75f, 13.5f, 9.5f);
                addRoundedRect(mTmp, 1.5f);
                mTmp.set(6.5f, 9.5f, 17.5f, 13.25f);
                addRoundedRect(mTmp, 1.2f);
                mPath.moveTo(7.25f, 13.25f);
                mPath.lineTo(6.25f, 21.0f);
                mPath.lineTo(17.75f, 21.0f);
                mPath.lineTo(16.75f, 13.25f);
                addLine(10.25f, 17.0f, 10.0f, 21.0f);
                addLine(13.75f, 17.0f, 14.0f, 21.0f);
                break;
            case MIC:
                mTmp.set(9.0f, 3.0f, 15.0f, 14.5f);
                addRoundedRect(mTmp, 3.0f);
                mTmp.set(5.75f, 6.5f, 18.25f, 17.0f);
                mPath.addArc(mTmp, 0.0f, 180.0f);
                addLine(12.0f, 17.0f, 12.0f, 21.0f);
                break;
            case UNDO:
                mPath.moveTo(5.0f, 10.0f);
                mPath.lineTo(15.0f, 10.0f);
                mPath.quadTo(20.0f, 10.0f, 20.0f, 14.5f);
                mPath.quadTo(20.0f, 19.0f, 15.0f, 19.0f);
                mPath.lineTo(9.0f, 19.0f);
                mPath.moveTo(8.75f, 6.25f);
                mPath.lineTo(5.0f, 10.0f);
                mPath.lineTo(8.75f, 13.75f);
                break;
            case REDO:
                mPath.moveTo(19.0f, 10.0f);
                mPath.lineTo(9.0f, 10.0f);
                mPath.quadTo(4.0f, 10.0f, 4.0f, 14.5f);
                mPath.quadTo(4.0f, 19.0f, 9.0f, 19.0f);
                mPath.lineTo(15.0f, 19.0f);
                mPath.moveTo(15.25f, 6.25f);
                mPath.lineTo(19.0f, 10.0f);
                mPath.lineTo(15.25f, 13.75f);
                break;
            case COPY:
                mTmp.set(8.5f, 8.0f, 19.5f, 20.5f);
                addRoundedRect(mTmp, 2.5f);
                mPath.moveTo(5.0f, 15.5f);
                mPath.lineTo(5.0f, 6.0f);
                mPath.quadTo(5.0f, 3.75f, 7.25f, 3.75f);
                mPath.lineTo(15.5f, 3.75f);
                break;
            case CUT:
                mPath.addCircle(7.0f, 17.25f, 2.75f, Path.Direction.CW);
                mPath.addCircle(17.0f, 17.25f, 2.75f, Path.Direction.CW);
                addLine(8.9f, 15.2f, 16.5f, 3.75f);
                addLine(15.1f, 15.2f, 7.5f, 3.75f);
                break;
            case TO_START:
                addLine(5.0f, 5.5f, 5.0f, 18.5f);
                addLine(19.5f, 12.0f, 9.0f, 12.0f);
                mPath.moveTo(13.0f, 8.0f);
                mPath.lineTo(9.0f, 12.0f);
                mPath.lineTo(13.0f, 16.0f);
                break;
            case TO_END:
                addLine(19.0f, 5.5f, 19.0f, 18.5f);
                addLine(4.5f, 12.0f, 15.0f, 12.0f);
                mPath.moveTo(11.0f, 8.0f);
                mPath.lineTo(15.0f, 12.0f);
                mPath.lineTo(11.0f, 16.0f);
                break;
            case CLEAR_TEXT:
                mPath.moveTo(8.5f, 5.75f);
                mPath.lineTo(19.0f, 5.75f);
                mPath.quadTo(21.25f, 5.75f, 21.25f, 8.0f);
                mPath.lineTo(21.25f, 16.0f);
                mPath.quadTo(21.25f, 18.25f, 19.0f, 18.25f);
                mPath.lineTo(8.5f, 18.25f);
                mPath.lineTo(2.75f, 12.0f);
                mPath.close();
                addLine(11.5f, 9.5f, 16.5f, 14.5f);
                addLine(16.5f, 9.5f, 11.5f, 14.5f);
                break;
            case PENCIL:
                mPath.moveTo(4.5f, 19.5f);
                mPath.lineTo(5.25f, 15.75f);
                mPath.lineTo(15.5f, 5.5f);
                mPath.quadTo(16.75f, 4.25f, 18.0f, 5.5f);
                mPath.lineTo(18.5f, 6.0f);
                mPath.quadTo(19.75f, 7.25f, 18.5f, 8.5f);
                mPath.lineTo(8.25f, 18.75f);
                mPath.close();
                addLine(13.5f, 7.5f, 16.5f, 10.5f);
                break;
            case EMOJI:
                mPath.addCircle(12.0f, 12.0f, 8.75f, Path.Direction.CW);
                mTmp.set(8.0f, 9.5f, 16.0f, 16.25f);
                mPath.addArc(mTmp, 25.0f, 130.0f);
                mDots.addCircle(9.25f, 10.0f, 1.1f, Path.Direction.CW);
                mDots.addCircle(14.75f, 10.0f, 1.1f, Path.Direction.CW);
                break;
            case TRANSLATE:
                addLine(3.5f, 6.0f, 12.5f, 6.0f);
                addLine(8.0f, 3.5f, 8.0f, 6.0f);
                mPath.moveTo(5.25f, 6.0f);
                mPath.quadTo(7.0f, 12.0f, 11.5f, 14.5f);
                mPath.moveTo(10.75f, 6.0f);
                mPath.quadTo(9.25f, 11.5f, 4.0f, 14.5f);
                mPath.moveTo(12.75f, 20.5f);
                mPath.lineTo(16.5f, 10.5f);
                mPath.lineTo(20.25f, 20.5f);
                mPath.moveTo(14.1f, 17.0f);
                mPath.lineTo(18.9f, 17.0f);
                break;
        }
    }

    private void addLine(float x1, float y1, float x2, float y2) {
        mPath.moveTo(x1, y1);
        mPath.lineTo(x2, y2);
    }

    private void addRoundedRect(RectF rect, float radius) {
        float r = Math.min(radius, Math.min(rect.width(), rect.height()) / 2.0f);
        float d = 2.0f * r;
        mPath.moveTo(rect.left + r, rect.top);
        mPath.lineTo(rect.right - r, rect.top);
        mArc.set(rect.right - d, rect.top, rect.right, rect.top + d);
        mPath.arcTo(mArc, 270.0f, 90.0f, false);
        mPath.lineTo(rect.right, rect.bottom - r);
        mArc.set(rect.right - d, rect.bottom - d, rect.right, rect.bottom);
        mPath.arcTo(mArc, 0.0f, 90.0f, false);
        mPath.lineTo(rect.left + r, rect.bottom);
        mArc.set(rect.left, rect.bottom - d, rect.left + d, rect.bottom);
        mPath.arcTo(mArc, 90.0f, 90.0f, false);
        mPath.lineTo(rect.left, rect.top + r);
        mArc.set(rect.left, rect.top, rect.left + d, rect.top + d);
        mPath.arcTo(mArc, 180.0f, 90.0f, false);
        mPath.close();
    }
}
