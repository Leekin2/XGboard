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
    private final Path mRoundRect = new Path();
    private final RectF mTmp = new RectF();
    private final RectF mArc = new RectF();
    private int mType;
    private int mSize = -1;
    private int mBaseColor;
    private int mAlpha = 255;
    private ColorStateList mTint;

    XiaomiLineIcon(int type, int color) {
        mType = type;
        mBaseColor = color;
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
        if (mBaseColor != color) {
            mBaseColor = color;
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
        int baseA = (mBaseColor >>> 24) & 0xFF;
        int effA = (baseA * mAlpha + 127) / 255;
        mPaint.setColor((mBaseColor & 0x00FFFFFF) | (effA << 24));
    }

    private boolean applyTint() {
        if (mTint == null) return false;
        int next = mTint.getColorForState(getState(), mTint.getDefaultColor());
        if (next == mBaseColor) return false;
        mBaseColor = next;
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
        mPaint.setStrokeWidth(1.8f);
        mPaint.setStyle(Paint.Style.STROKE);
        mPath.reset();

        switch (mType) {
            case COLLAPSE:
                mPath.moveTo(6.0f, 9.5f);
                mPath.lineTo(12.0f, 15.5f);
                mPath.lineTo(18.0f, 9.5f);
                canvas.drawPath(mPath, mPaint);
                break;
            case CLIPBOARD:
                mTmp.set(5.5f, 4.5f, 18.5f, 21.0f);
                drawRoundedRect(canvas, mTmp, 3.0f);
                mTmp.set(9.0f, 2.5f, 15.0f, 6.5f);
                drawRoundedRect(canvas, mTmp, 1.5f);
                canvas.drawLine(9.0f, 11.5f, 15.0f, 11.5f, mPaint);
                canvas.drawLine(9.0f, 15.5f, 13.0f, 15.5f, mPaint);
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
                canvas.drawPath(mPath, mPaint);
                canvas.drawLine(8.0f, 9.0f, 16.0f, 9.0f, mPaint);
                canvas.drawLine(8.0f, 12.5f, 13.0f, 12.5f, mPaint);
                break;
            case GLOBE:
                canvas.drawCircle(12.0f, 12.0f, 8.5f, mPaint);
                mTmp.set(8.3f, 3.5f, 15.7f, 20.5f);
                canvas.drawOval(mTmp, mPaint);
                canvas.drawLine(3.5f, 12.0f, 20.5f, 12.0f, mPaint);
                break;
            case PIN:
                mPaint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(12.0f, 9.0f, 4.5f, mPaint);
                mPaint.setStyle(Paint.Style.STROKE);
                canvas.drawLine(12.0f, 13.0f, 12.0f, 20.0f, mPaint);
                break;
            case CLOSE:
                canvas.drawLine(7.0f, 7.0f, 17.0f, 17.0f, mPaint);
                canvas.drawLine(17.0f, 7.0f, 7.0f, 17.0f, mPaint);
                break;
            case PLUS:
                canvas.drawLine(12.0f, 6.0f, 12.0f, 18.0f, mPaint);
                canvas.drawLine(6.0f, 12.0f, 18.0f, 12.0f, mPaint);
                break;
            case TRASH:
                canvas.drawLine(5.0f, 7.0f, 19.0f, 7.0f, mPaint);
                mPath.moveTo(7.0f, 7.0f);
                mPath.lineTo(8.0f, 20.0f);
                mPath.lineTo(16.0f, 20.0f);
                mPath.lineTo(17.0f, 7.0f);
                canvas.drawPath(mPath, mPaint);
                canvas.drawLine(10.0f, 4.0f, 14.0f, 4.0f, mPaint);
                break;
            case KEYBOARD:
                mTmp.set(2.75f, 5.25f, 21.25f, 18.75f);
                drawRoundedRect(canvas, mTmp, 3.0f);
                mPaint.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 4; i++) {
                    float left = 6.2f + (i * 3.5f);
                    float right = 7.8f + (i * 3.5f);
                    canvas.drawRect(left, 8.4f, right, 10.0f, mPaint);
                    canvas.drawRect(left, 11.4f, right, 13.0f, mPaint);
                }
                mPaint.setStyle(Paint.Style.STROKE);
                canvas.drawLine(8.5f, 15.6f, 15.5f, 15.6f, mPaint);
                break;
            case CARDS:
                mPath.moveTo(4.0f, 14.5f);
                mPath.lineTo(4.0f, 6.0f);
                mPath.quadTo(4.0f, 3.5f, 6.5f, 3.5f);
                mPath.lineTo(14.5f, 3.5f);
                mPath.quadTo(17.0f, 3.5f, 17.0f, 6.0f);
                canvas.drawPath(mPath, mPaint);
                mTmp.set(7.5f, 7.5f, 20.5f, 21.0f);
                drawRoundedRect(canvas, mTmp, 2.5f);
                canvas.drawLine(10.5f, 12.5f, 17.5f, 12.5f, mPaint);
                canvas.drawLine(10.5f, 16.0f, 17.5f, 16.0f, mPaint);
                break;
            case SELECT_ALL:
                mPaint.setStyle(Paint.Style.FILL);
                for (int i = 0; i <= 4; i++) {
                    float pos = (i * 3.25f) + 5.5f;
                    canvas.drawCircle(pos, 5.5f, 1.1f, mPaint);
                    canvas.drawCircle(pos, 18.5f, 1.1f, mPaint);
                    if (i > 0 && i < 4) {
                        canvas.drawCircle(5.5f, pos, 1.1f, mPaint);
                        canvas.drawCircle(18.5f, pos, 1.1f, mPaint);
                    }
                }
                mPaint.setStyle(Paint.Style.STROKE);
                mTmp.set(9.25f, 9.25f, 14.75f, 14.75f);
                drawRoundedRect(canvas, mTmp, 1.3f);
                break;
            case CHECK:
                mPath.moveTo(5.0f, 12.5f);
                mPath.lineTo(10.0f, 17.0f);
                mPath.lineTo(19.0f, 7.5f);
                canvas.drawPath(mPath, mPaint);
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
                canvas.drawPath(mPath, mPaint);
                canvas.drawLine(8.5f, 12.0f, 15.5f, 12.0f, mPaint);
                break;
            case BACK:
                mPath.moveTo(14.5f, 5.5f);
                mPath.lineTo(8.0f, 12.0f);
                mPath.lineTo(14.5f, 18.5f);
                canvas.drawPath(mPath, mPaint);
                break;
            case BRUSH:
                mTmp.set(10.5f, 2.75f, 13.5f, 9.5f);
                drawRoundedRect(canvas, mTmp, 1.5f);
                mTmp.set(6.5f, 9.5f, 17.5f, 13.25f);
                drawRoundedRect(canvas, mTmp, 1.2f);
                mPath.moveTo(7.25f, 13.25f);
                mPath.lineTo(6.25f, 21.0f);
                mPath.lineTo(17.75f, 21.0f);
                mPath.lineTo(16.75f, 13.25f);
                canvas.drawPath(mPath, mPaint);
                canvas.drawLine(10.25f, 17.0f, 10.0f, 21.0f, mPaint);
                canvas.drawLine(13.75f, 17.0f, 14.0f, 21.0f, mPaint);
                break;
            case MIC:
                mTmp.set(9.0f, 3.0f, 15.0f, 14.5f);
                drawRoundedRect(canvas, mTmp, 3.0f);
                mTmp.set(5.75f, 6.5f, 18.25f, 17.0f);
                canvas.drawArc(mTmp, 0.0f, 180.0f, false, mPaint);
                canvas.drawLine(12.0f, 17.0f, 12.0f, 21.0f, mPaint);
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
                canvas.drawPath(mPath, mPaint);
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
                canvas.drawPath(mPath, mPaint);
                break;
            case COPY:
                mTmp.set(8.5f, 8.0f, 19.5f, 20.5f);
                drawRoundedRect(canvas, mTmp, 2.5f);
                mPath.moveTo(5.0f, 15.5f);
                mPath.lineTo(5.0f, 6.0f);
                mPath.quadTo(5.0f, 3.75f, 7.25f, 3.75f);
                mPath.lineTo(15.5f, 3.75f);
                canvas.drawPath(mPath, mPaint);
                break;
            case CUT:
                canvas.drawCircle(7.0f, 17.25f, 2.75f, mPaint);
                canvas.drawCircle(17.0f, 17.25f, 2.75f, mPaint);
                canvas.drawLine(8.9f, 15.2f, 16.5f, 3.75f, mPaint);
                canvas.drawLine(15.1f, 15.2f, 7.5f, 3.75f, mPaint);
                break;
            case TO_START:
                canvas.drawLine(5.0f, 5.5f, 5.0f, 18.5f, mPaint);
                canvas.drawLine(19.5f, 12.0f, 9.0f, 12.0f, mPaint);
                mPath.moveTo(13.0f, 8.0f);
                mPath.lineTo(9.0f, 12.0f);
                mPath.lineTo(13.0f, 16.0f);
                canvas.drawPath(mPath, mPaint);
                break;
            case TO_END:
                canvas.drawLine(19.0f, 5.5f, 19.0f, 18.5f, mPaint);
                canvas.drawLine(4.5f, 12.0f, 15.0f, 12.0f, mPaint);
                mPath.moveTo(11.0f, 8.0f);
                mPath.lineTo(15.0f, 12.0f);
                mPath.lineTo(11.0f, 16.0f);
                canvas.drawPath(mPath, mPaint);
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
                canvas.drawPath(mPath, mPaint);
                canvas.drawLine(11.5f, 9.5f, 16.5f, 14.5f, mPaint);
                canvas.drawLine(16.5f, 9.5f, 11.5f, 14.5f, mPaint);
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
                canvas.drawPath(mPath, mPaint);
                canvas.drawLine(13.5f, 7.5f, 16.5f, 10.5f, mPaint);
                break;
            case EMOJI:
                canvas.drawCircle(12.0f, 12.0f, 8.75f, mPaint);
                mTmp.set(8.0f, 9.5f, 16.0f, 16.25f);
                canvas.drawArc(mTmp, 25.0f, 130.0f, false, mPaint);
                mPaint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(9.25f, 10.0f, 1.1f, mPaint);
                canvas.drawCircle(14.75f, 10.0f, 1.1f, mPaint);
                mPaint.setStyle(Paint.Style.STROKE);
                break;
            case TRANSLATE:
                canvas.drawLine(3.5f, 6.0f, 12.5f, 6.0f, mPaint);
                canvas.drawLine(8.0f, 3.5f, 8.0f, 6.0f, mPaint);
                mPath.moveTo(5.25f, 6.0f);
                mPath.quadTo(7.0f, 12.0f, 11.5f, 14.5f);
                mPath.moveTo(10.75f, 6.0f);
                mPath.quadTo(9.25f, 11.5f, 4.0f, 14.5f);
                mPath.moveTo(12.75f, 20.5f);
                mPath.lineTo(16.5f, 10.5f);
                mPath.lineTo(20.25f, 20.5f);
                mPath.moveTo(14.1f, 17.0f);
                mPath.lineTo(18.9f, 17.0f);
                canvas.drawPath(mPath, mPaint);
                break;
        }
        canvas.restore();
    }

    private void drawRoundedRect(Canvas canvas, RectF rect, float radius) {
        float r = Math.min(radius, Math.min(rect.width(), rect.height()) / 2.0f);
        float d = 2.0f * r;
        mRoundRect.reset();
        mRoundRect.moveTo(rect.left + r, rect.top);
        mRoundRect.lineTo(rect.right - r, rect.top);
        mArc.set(rect.right - d, rect.top, rect.right, rect.top + d);
        mRoundRect.arcTo(mArc, 270.0f, 90.0f, false);
        mRoundRect.lineTo(rect.right, rect.bottom - r);
        mArc.set(rect.right - d, rect.bottom - d, rect.right, rect.bottom);
        mRoundRect.arcTo(mArc, 0.0f, 90.0f, false);
        mRoundRect.lineTo(rect.left + r, rect.bottom);
        mArc.set(rect.left, rect.bottom - d, rect.left + d, rect.bottom);
        mRoundRect.arcTo(mArc, 90.0f, 90.0f, false);
        mRoundRect.lineTo(rect.left, rect.top + r);
        mArc.set(rect.left, rect.top, rect.left + d, rect.top + d);
        mRoundRect.arcTo(mArc, 180.0f, 90.0f, false);
        mRoundRect.close();
        canvas.drawPath(mRoundRect, mPaint);
    }
}
