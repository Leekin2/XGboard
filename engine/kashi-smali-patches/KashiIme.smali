.class public final Lcom/kashi/imebar/phrase/KashiIme;
.super Ljava/lang/Object;
.source "KashiIme.java"


# static fields
.field static final CLIP:Ljava/lang/String; = "com.miui.inputmethod.MiuiClipboardManager"

.field public static final GBOARD:Ljava/lang/String; = "com.google.android.inputmethod.latin"

.field static final H:Landroid/os/Handler;

.field static final ICON_TOP_DP:I = 0x6

.field public static volatile LOADER:Ljava/lang/ClassLoader; = null

.field static final MGR:Ljava/lang/String; = "com.miui.inputmethod.InputMethodBottomManager"

.field static final ON_DRAW:Landroid/view/ViewTreeObserver$OnDrawListener;

.field static final ON_LAYOUT:Landroid/view/ViewTreeObserver$OnGlobalLayoutListener;

.field static final SAMPLE:Ljava/lang/Runnable;

.field static final TAG:Ljava/lang/String; = "KashiPhrase"

.field static final UTIL:Ljava/lang/String; = "com.miui.inputmethod.InputMethodUtil"

.field static final XIAOMI_IMES:Ljava/util/List;
    .annotation system Ldalvik/annotation/Signature;
        value = {
            "Ljava/util/List<",
            "Ljava/lang/String;",
            ">;"
        }
    .end annotation
.end field

.field static sApplied:I

.field static sCopying:Z

.field static sInsetsFrame:Landroid/view/View;

.field static sObserver:Landroid/view/ViewTreeObserver;

.field static sStripped:Z

.field static final sTrimmed:Ljava/util/WeakHashMap;
    .annotation system Ldalvik/annotation/Signature;
        value = {
            "Ljava/util/WeakHashMap<",
            "Landroid/view/View;",
            "[I>;"
        }
    .end annotation
.end field


# direct methods
.method static constructor <clinit>()V
    .locals 6

    .line 41
    const-string v4, "com.baidu.input_heisha"

    const-string v5, "com.xiaomi.type"

    const-string v0, "com.iflytek.inputmethod.miui"

    const-string v1, "com.sohu.inputmethod.sogou.xiaomi"

    const-string v2, "com.baidu.input_mi"

    const-string v3, "com.iflytek.inputmethod.blackshark"

    filled-new-array/range {v0 .. v5}, [Ljava/lang/String;

    move-result-object v0

    invoke-static {v0}, Ljava/util/Arrays;->asList([Ljava/lang/Object;)Ljava/util/List;

    move-result-object v0

    sput-object v0, Lcom/kashi/imebar/phrase/KashiIme;->XIAOMI_IMES:Ljava/util/List;

    .line 45
    new-instance v0, Landroid/os/Handler;

    invoke-static {}, Landroid/os/Looper;->getMainLooper()Landroid/os/Looper;

    move-result-object v1

    invoke-direct {v0, v1}, Landroid/os/Handler;-><init>(Landroid/os/Looper;)V

    sput-object v0, Lcom/kashi/imebar/phrase/KashiIme;->H:Landroid/os/Handler;

    .line 48
    const-class v0, Lcom/kashi/imebar/phrase/KashiIme;

    invoke-virtual {v0}, Ljava/lang/Class;->getClassLoader()Ljava/lang/ClassLoader;

    move-result-object v0

    sput-object v0, Lcom/kashi/imebar/phrase/KashiIme;->LOADER:Ljava/lang/ClassLoader;

    .line 147
    new-instance v0, Lcom/kashi/imebar/phrase/KashiIme$1;

    invoke-direct {v0}, Lcom/kashi/imebar/phrase/KashiIme$1;-><init>()V

    sput-object v0, Lcom/kashi/imebar/phrase/KashiIme;->SAMPLE:Ljava/lang/Runnable;

    .line 148
    new-instance v0, Lcom/kashi/imebar/phrase/KashiIme$2;

    invoke-direct {v0}, Lcom/kashi/imebar/phrase/KashiIme$2;-><init>()V

    sput-object v0, Lcom/kashi/imebar/phrase/KashiIme;->ON_DRAW:Landroid/view/ViewTreeObserver$OnDrawListener;

    .line 149
    new-instance v0, Lcom/kashi/imebar/phrase/KashiIme$3;

    invoke-direct {v0}, Lcom/kashi/imebar/phrase/KashiIme$3;-><init>()V

    sput-object v0, Lcom/kashi/imebar/phrase/KashiIme;->ON_LAYOUT:Landroid/view/ViewTreeObserver$OnGlobalLayoutListener;

    .line 319
    new-instance v0, Ljava/util/WeakHashMap;

    invoke-direct {v0}, Ljava/util/WeakHashMap;-><init>()V

    sput-object v0, Lcom/kashi/imebar/phrase/KashiIme;->sTrimmed:Ljava/util/WeakHashMap;

    return-void
.end method

.method private constructor <init>()V
    .locals 0

    .line 50
    invoke-direct {p0}, Ljava/lang/Object;-><init>()V

    return-void
.end method

.method static apply(I)V
    .locals 9

    const/high16 v0, -0x1000000

    or-int/2addr p0, v0

    .line 266
    invoke-static {}, Lcom/kashi/imebar/phrase/KashiIme;->bottomView()Landroid/view/View;

    move-result-object v0

    if-nez v0, :cond_0

    goto :goto_0

    .line 268
    :cond_0
    invoke-virtual {v0}, Landroid/view/View;->getBackground()Landroid/graphics/drawable/Drawable;

    move-result-object v0

    .line 269
    sget v1, Lcom/kashi/imebar/phrase/KashiIme;->sApplied:I

    if-ne p0, v1, :cond_1

    instance-of v1, v0, Landroid/graphics/drawable/ColorDrawable;

    if-eqz v1, :cond_1

    check-cast v0, Landroid/graphics/drawable/ColorDrawable;

    invoke-virtual {v0}, Landroid/graphics/drawable/ColorDrawable;->getColor()I

    move-result v0

    if-ne v0, p0, :cond_1

    :goto_0
    return-void

    .line 270
    :cond_1
    sput p0, Lcom/kashi/imebar/phrase/KashiIme;->sApplied:I

    .line 271
    invoke-static {p0}, Lcom/kashi/imebar/phrase/KashiIme;->isDark(I)Z

    move-result v0

    if-eqz v0, :cond_2

    const v1, -0x33000001    # -1.3421772E8f

    goto :goto_1

    :cond_2
    const/high16 v1, -0x67000000

    :goto_1
    if-eqz v0, :cond_3

    const v2, 0x23ffffff

    goto :goto_2

    :cond_3
    const/high16 v2, 0x1e000000

    :goto_2
    const/4 v3, 0x4

    .line 275
    new-array v3, v3, [Ljava/lang/Class;

    sget-object v4, Ljava/lang/Boolean;->TYPE:Ljava/lang/Class;

    const/4 v5, 0x0

    aput-object v4, v3, v5

    sget-object v4, Ljava/lang/Integer;->TYPE:Ljava/lang/Class;

    const/4 v6, 0x1

    aput-object v4, v3, v6

    sget-object v4, Ljava/lang/Integer;->TYPE:Ljava/lang/Class;

    const/4 v7, 0x2

    aput-object v4, v3, v7

    const/4 v4, 0x3

    sget-object v8, Ljava/lang/Integer;->TYPE:Ljava/lang/Class;

    aput-object v8, v3, v4

    .line 276
    invoke-static {v6}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;

    move-result-object v4

    invoke-static {p0}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;

    move-result-object p0

    invoke-static {v1}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;

    move-result-object v1

    invoke-static {v2}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;

    move-result-object v2

    filled-new-array {v4, p0, v1, v2}, [Ljava/lang/Object;

    move-result-object p0

    .line 275
    const-string v1, "com.miui.inputmethod.InputMethodBottomManager"

    const-string v2, "setBottomColor"

    invoke-static {v1, v2, v3, p0}, Lcom/kashi/imebar/phrase/KashiIme;->scall(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Class;[Ljava/lang/Object;)V

    .line 277
    new-array p0, v6, [Ljava/lang/Class;

    sget-object v2, Ljava/lang/Integer;->TYPE:Ljava/lang/Class;

    aput-object v2, p0, v5

    if-eqz v0, :cond_4

    move v6, v7

    :cond_4
    invoke-static {v6}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;

    move-result-object v0

    filled-new-array {v0}, [Ljava/lang/Object;

    move-result-object v0

    const-string v2, "setMiuiPhraseThemeFollowInputMethod"

    invoke-static {v1, v2, p0, v0}, Lcom/kashi/imebar/phrase/KashiIme;->scall(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Class;[Ljava/lang/Object;)V

    return-void
.end method

.method static barShown()Z
    .locals 3

    .line 405
    const-string v0, "com.miui.inputmethod.InputMethodUtil"

    const-string v1, "sCanShowMiuiBottom"

    invoke-static {v0, v1}, Lcom/kashi/imebar/phrase/KashiIme;->sget(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/Object;

    move-result-object v0

    .line 406
    invoke-static {}, Lcom/kashi/imebar/phrase/KashiIme;->helper()Ljava/lang/Object;

    move-result-object v1

    const-string v2, "mMiuiBottomArea"

    invoke-static {v1, v2}, Lcom/kashi/imebar/phrase/KashiIme;->iget(Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/Object;

    move-result-object v1

    .line 407
    sget-object v2, Ljava/lang/Boolean;->TRUE:Ljava/lang/Boolean;

    invoke-virtual {v2, v0}, Ljava/lang/Boolean;->equals(Ljava/lang/Object;)Z

    move-result v0

    if-eqz v0, :cond_0

    instance-of v0, v1, Landroid/view/View;

    if-eqz v0, :cond_0

    check-cast v1, Landroid/view/View;

    invoke-virtual {v1}, Landroid/view/View;->getVisibility()I

    move-result v0

    if-nez v0, :cond_0

    const/4 v0, 0x1

    return v0

    :cond_0
    const/4 v0, 0x0

    return v0
.end method

.method static bottomView()Landroid/view/View;
    .locals 2

    .line 104
    const-string v0, "com.miui.inputmethod.InputMethodBottomManager"

    const-string v1, "sBottomView"

    invoke-static {v0, v1}, Lcom/kashi/imebar/phrase/KashiIme;->sget(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/Object;

    move-result-object v0

    .line 105
    instance-of v1, v0, Landroid/view/View;

    if-eqz v1, :cond_0

    check-cast v0, Landroid/view/View;

    return-object v0

    :cond_0
    const/4 v0, 0x0

    return-object v0
.end method

.method static defaultIme(Landroid/content/Context;)Ljava/lang/String;
    .locals 3

    const/4 v0, 0x0

    if-nez p0, :cond_0

    return-object v0

    .line 111
    :cond_0
    :try_start_0
    invoke-virtual {p0}, Landroid/content/Context;->getContentResolver()Landroid/content/ContentResolver;

    move-result-object p0

    const-string v1, "default_input_method"

    invoke-static {p0, v1}, Landroid/provider/Settings$Secure;->getString(Landroid/content/ContentResolver;Ljava/lang/String;)Ljava/lang/String;

    move-result-object p0

    if-eqz p0, :cond_3

    .line 112
    invoke-virtual {p0}, Ljava/lang/String;->isEmpty()Z

    move-result v1

    if-eqz v1, :cond_1

    goto :goto_0

    :cond_1
    const/16 v1, 0x2f

    .line 113
    invoke-virtual {p0, v1}, Ljava/lang/String;->indexOf(I)I

    move-result v1

    if-lez v1, :cond_2

    const/4 v2, 0x0

    .line 114
    invoke-virtual {p0, v2, v1}, Ljava/lang/String;->substring(II)Ljava/lang/String;

    move-result-object p0
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    :cond_2
    return-object p0

    :catchall_0
    :cond_3
    :goto_0
    return-object v0
.end method

.method static dominant(Landroid/graphics/Bitmap;)I
    .locals 10

    .line 243
    invoke-virtual {p0}, Landroid/graphics/Bitmap;->getWidth()I

    move-result v3

    invoke-virtual {p0}, Landroid/graphics/Bitmap;->getHeight()I

    move-result v7

    mul-int v8, v3, v7

    .line 244
    new-array v1, v8, [I

    const/4 v4, 0x0

    const/4 v5, 0x0

    const/4 v2, 0x0

    move v6, v3

    move-object v0, p0

    .line 245
    invoke-virtual/range {v0 .. v7}, Landroid/graphics/Bitmap;->getPixels([IIIIIII)V

    .line 246
    new-instance p0, Ljava/util/HashMap;

    invoke-direct {p0}, Ljava/util/HashMap;-><init>()V

    const/4 v0, 0x0

    move v2, v0

    move v3, v2

    move v4, v3

    :goto_0
    if-ge v2, v8, :cond_2

    .line 248
    aget v5, v1, v2

    ushr-int/lit8 v6, v5, 0x18

    const/16 v7, 0xf0

    if-ge v6, v7, :cond_0

    goto :goto_1

    .line 250
    :cond_0
    invoke-static {v5}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;

    move-result-object v6

    const/4 v7, 0x1

    invoke-static {v7}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;

    move-result-object v7

    new-instance v9, Lcom/kashi/imebar/phrase/KashiIme$6;

    invoke-direct {v9}, Lcom/kashi/imebar/phrase/KashiIme$6;-><init>()V

    invoke-interface {p0, v6, v7, v9}, Ljava/util/Map;->merge(Ljava/lang/Object;Ljava/lang/Object;Ljava/util/function/BiFunction;)Ljava/lang/Object;

    move-result-object v6

    check-cast v6, Ljava/lang/Integer;

    invoke-virtual {v6}, Ljava/lang/Integer;->intValue()I

    move-result v6

    if-le v6, v3, :cond_1

    move v4, v5

    move v3, v6

    :cond_1
    :goto_1
    add-int/lit8 v2, v2, 0x1

    goto :goto_0

    :cond_2
    if-lez v3, :cond_3

    return v4

    :cond_3
    return v0
.end method

.method static dropOldEmojiFunction(Landroid/content/Context;)V
    .locals 11

    .line 426
    const-string v0, "1"

    if-nez p0, :cond_0

    goto :goto_2

    .line 428
    :cond_0
    :try_start_0
    const-string v1, "full_screen_keyboard_left_function"

    const-string v2, "switch_input_method"

    filled-new-array {v1, v2, v0}, [Ljava/lang/String;

    move-result-object v1

    const-string v2, "full_screen_keyboard_right_function"

    const-string v3, "clipboard_phrase"

    const-string v4, "0"

    filled-new-array {v2, v3, v4}, [Ljava/lang/String;

    move-result-object v2

    filled-new-array {v1, v2}, [[Ljava/lang/String;

    move-result-object v1

    const/4 v2, 0x0

    move v3, v2

    :goto_0
    const/4 v4, 0x2

    if-ge v3, v4, :cond_2

    .line 430
    aget-object v5, v1, v3

    .line 431
    const-string v6, "kashi_emoji"

    invoke-virtual {p0}, Landroid/content/Context;->getContentResolver()Landroid/content/ContentResolver;

    move-result-object v7

    aget-object v8, v5, v2

    invoke-static {v7, v8}, Landroid/provider/Settings$Secure;->getString(Landroid/content/ContentResolver;Ljava/lang/String;)Ljava/lang/String;

    move-result-object v7

    invoke-virtual {v6, v7}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v6

    if-nez v6, :cond_1

    goto :goto_1

    .line 432
    :cond_1
    const-string v6, "com.miui.inputmethod.InputMethodUtil"

    const-string v7, "setBottomSelectValue"

    const/4 v8, 0x3

    new-array v8, v8, [Ljava/lang/Class;

    const-class v9, Landroid/content/Context;

    aput-object v9, v8, v2

    const-class v9, Ljava/lang/String;

    const/4 v10, 0x1

    aput-object v9, v8, v10

    sget-object v9, Ljava/lang/Boolean;->TYPE:Ljava/lang/Class;

    aput-object v9, v8, v4

    aget-object v9, v5, v10

    aget-object v4, v5, v4

    .line 433
    invoke-virtual {v0, v4}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v4

    invoke-static {v4}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;

    move-result-object v4

    filled-new-array {p0, v9, v4}, [Ljava/lang/Object;

    move-result-object v4

    .line 432
    invoke-static {v6, v7, v8, v4}, Lcom/kashi/imebar/phrase/KashiIme;->scall(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Class;[Ljava/lang/Object;)V
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    :goto_1
    add-int/lit8 v3, v3, 0x1

    goto :goto_0

    :cond_2
    :goto_2
    return-void

    :catchall_0
    move-exception p0

    .line 436
    const-string v0, "KashiPhrase"

    const-string v1, "dropOldEmojiFunction"

    invoke-static {v0, v1, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    return-void
.end method

.method static fixPadding()V
    .locals 7

    .line 292
    invoke-static {}, Lcom/kashi/imebar/phrase/KashiIme;->inputFrame()Landroid/view/ViewGroup;

    move-result-object v0

    if-nez v0, :cond_0

    goto :goto_2

    .line 294
    :cond_0
    sget-object v1, Lcom/kashi/imebar/phrase/KashiIme;->sInsetsFrame:Landroid/view/View;

    if-eq v0, v1, :cond_1

    .line 295
    sput-object v0, Lcom/kashi/imebar/phrase/KashiIme;->sInsetsFrame:Landroid/view/View;

    .line 296
    new-instance v1, Lcom/kashi/imebar/phrase/KashiIme$0;

    invoke-direct {v1}, Lcom/kashi/imebar/phrase/KashiIme$0;-><init>()V

    invoke-virtual {v0, v1}, Landroid/view/View;->setOnApplyWindowInsetsListener(Landroid/view/View$OnApplyWindowInsetsListener;)V

    .line 297
    invoke-virtual {v0}, Landroid/view/View;->requestApplyInsets()V

    .line 299
    :cond_1
    invoke-static {}, Lcom/kashi/imebar/phrase/KashiIme;->barShown()Z

    move-result v1

    .line 300
    sget-boolean v2, Lcom/kashi/imebar/phrase/KashiIme;->sStripped:Z

    if-eq v1, v2, :cond_2

    .line 301
    sput-boolean v1, Lcom/kashi/imebar/phrase/KashiIme;->sStripped:Z

    .line 302
    invoke-virtual {v0}, Landroid/view/View;->requestApplyInsets()V

    .line 304
    :cond_2
    invoke-static {v0, v1}, Lcom/kashi/imebar/phrase/KashiIme;->trimKeyboardGap(Landroid/view/View;Z)V

    invoke-static {}, Lio/github/leekin2/xgboard/KashiBridge;->iconMargins()Z

    move-result v1

    if-nez v1, :xg_margins

    return-void

    :xg_margins

    .line 305
    invoke-virtual {v0}, Landroid/view/View;->getResources()Landroid/content/res/Resources;

    move-result-object v0

    invoke-virtual {v0}, Landroid/content/res/Resources;->getDisplayMetrics()Landroid/util/DisplayMetrics;

    move-result-object v0

    iget v0, v0, Landroid/util/DisplayMetrics;->density:F

    const/high16 v1, 0x40c00000    # 6.0f

    mul-float/2addr v0, v1

    invoke-static {v0}, Ljava/lang/Math;->round(F)I

    move-result v0

    .line 306
    const-string v1, "sLeftRedPoint"

    const-string v2, "sRightRedPoint"

    const-string v3, "sLeftButton"

    const-string v4, "sRightButton"

    filled-new-array {v3, v4, v1, v2}, [Ljava/lang/String;

    move-result-object v1

    const/4 v2, 0x0

    :goto_0
    const/4 v3, 0x4

    if-ge v2, v3, :cond_5

    aget-object v3, v1, v2

    .line 307
    const-string v4, "com.miui.inputmethod.InputMethodBottomManager"

    invoke-static {v4, v3}, Lcom/kashi/imebar/phrase/KashiIme;->sget(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/Object;

    move-result-object v3

    .line 308
    instance-of v4, v3, Landroid/view/View;

    if-nez v4, :cond_3

    goto :goto_1

    .line 309
    :cond_3
    check-cast v3, Landroid/view/View;

    .line 310
    invoke-virtual {v3}, Landroid/view/View;->getLayoutParams()Landroid/view/ViewGroup$LayoutParams;

    move-result-object v4

    .line 311
    instance-of v5, v4, Landroid/view/ViewGroup$MarginLayoutParams;

    if-eqz v5, :cond_4

    move-object v5, v4

    check-cast v5, Landroid/view/ViewGroup$MarginLayoutParams;

    iget v6, v5, Landroid/view/ViewGroup$MarginLayoutParams;->topMargin:I

    if-eq v6, v0, :cond_4

    .line 312
    iput v0, v5, Landroid/view/ViewGroup$MarginLayoutParams;->topMargin:I

    .line 313
    invoke-virtual {v3, v4}, Landroid/view/View;->setLayoutParams(Landroid/view/ViewGroup$LayoutParams;)V

    :cond_4
    :goto_1
    add-int/lit8 v2, v2, 0x1

    goto :goto_0

    :cond_5
    :goto_2
    return-void
.end method

.method static followKeyboardColour()Z
    .locals 2

    const/4 v0, 0x0

    .line 159
    invoke-static {v0}, Lcom/kashi/imebar/phrase/KashiIme;->imePackage(Landroid/content/Context;)Ljava/lang/String;

    move-result-object v0

    if-eqz v0, :cond_0

    .line 160
    sget-object v1, Lcom/kashi/imebar/phrase/KashiIme;->XIAOMI_IMES:Ljava/util/List;

    invoke-interface {v1, v0}, Ljava/util/List;->contains(Ljava/lang/Object;)Z

    move-result v0

    if-nez v0, :cond_0

    const/4 v0, 0x1

    return v0

    :cond_0
    const/4 v0, 0x0

    return v0
.end method

.method static helper()Ljava/lang/Object;
    .locals 2

    .line 95
    const-string v0, "com.miui.inputmethod.InputMethodBottomManager"

    const-string v1, "sBottomViewHelper"

    invoke-static {v0, v1}, Lcom/kashi/imebar/phrase/KashiIme;->sget(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/Object;

    move-result-object v0

    return-object v0
.end method

.method static iget(Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/Object;
    .locals 2

    const/4 v0, 0x0

    if-nez p0, :cond_0

    return-object v0

    .line 76
    :cond_0
    :try_start_0
    invoke-virtual {p0}, Ljava/lang/Object;->getClass()Ljava/lang/Class;

    move-result-object v1

    invoke-virtual {v1, p1}, Ljava/lang/Class;->getDeclaredField(Ljava/lang/String;)Ljava/lang/reflect/Field;

    move-result-object p1

    const/4 v1, 0x1

    .line 77
    invoke-virtual {p1, v1}, Ljava/lang/reflect/Field;->setAccessible(Z)V

    .line 78
    invoke-virtual {p1, p0}, Ljava/lang/reflect/Field;->get(Ljava/lang/Object;)Ljava/lang/Object;

    move-result-object p0
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    return-object p0

    :catchall_0
    return-object v0
.end method

.method static imePackage(Landroid/content/Context;)Ljava/lang/String;
    .locals 3

    .line 121
    invoke-static {}, Lcom/kashi/imebar/phrase/KashiIme;->helper()Ljava/lang/Object;

    move-result-object v0

    .line 122
    const-string v1, "mImePackageName"

    invoke-static {v0, v1}, Lcom/kashi/imebar/phrase/KashiIme;->iget(Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/Object;

    move-result-object v1

    .line 123
    instance-of v2, v1, Ljava/lang/String;

    if-eqz v2, :cond_0

    check-cast v1, Ljava/lang/String;

    invoke-virtual {v1}, Ljava/lang/String;->isEmpty()Z

    move-result v2

    if-nez v2, :cond_0

    return-object v1

    .line 124
    :cond_0
    const-string v1, "mInputMethodService"

    invoke-static {v0, v1}, Lcom/kashi/imebar/phrase/KashiIme;->iget(Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/Object;

    move-result-object v0

    .line 125
    instance-of v1, v0, Landroid/inputmethodservice/InputMethodService;

    if-eqz v1, :cond_1

    check-cast v0, Landroid/inputmethodservice/InputMethodService;

    invoke-virtual {v0}, Landroid/inputmethodservice/InputMethodService;->getPackageName()Ljava/lang/String;

    move-result-object p0

    return-object p0

    :cond_1
    if-nez p0, :cond_2

    .line 126
    const-string p0, "com.miui.inputmethod.InputMethodBottomManager"

    const-string v0, "mContext"

    invoke-static {p0, v0}, Lcom/kashi/imebar/phrase/KashiIme;->sget(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/Object;

    move-result-object p0

    check-cast p0, Landroid/content/Context;

    .line 127
    :cond_2
    invoke-static {p0}, Lcom/kashi/imebar/phrase/KashiIme;->defaultIme(Landroid/content/Context;)Ljava/lang/String;

    move-result-object p0

    return-object p0
.end method

.method static inputFrame()Landroid/view/ViewGroup;
    .locals 2

    .line 99
    invoke-static {}, Lcom/kashi/imebar/phrase/KashiIme;->helper()Ljava/lang/Object;

    move-result-object v0

    const-string v1, "mInputFrame"

    invoke-static {v0, v1}, Lcom/kashi/imebar/phrase/KashiIme;->iget(Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/Object;

    move-result-object v0

    .line 100
    instance-of v1, v0, Landroid/view/ViewGroup;

    if-eqz v1, :cond_0

    check-cast v0, Landroid/view/ViewGroup;

    return-object v0

    :cond_0
    const/4 v0, 0x0

    return-object v0
.end method

.method static isDark(I)Z
    .locals 6

    shr-int/lit8 v0, p0, 0x10

    and-int/lit16 v0, v0, 0xff

    shr-int/lit8 v1, p0, 0x8

    and-int/lit16 v1, v1, 0xff

    and-int/lit16 p0, p0, 0xff

    const-wide v2, 0x3fd322d0e5604189L    # 0.299

    int-to-double v4, v0

    mul-double/2addr v4, v2

    const-wide v2, 0x3fe2c8b439581062L    # 0.587

    int-to-double v0, v1

    mul-double/2addr v0, v2

    add-double/2addr v4, v0

    const-wide v0, 0x3fbd2f1a9fbe76c9L    # 0.114

    int-to-double v2, p0

    mul-double/2addr v2, v0

    add-double/2addr v4, v2

    const-wide v0, 0x4061800000000000L    # 140.0

    cmpg-double p0, v4, v0

    if-gez p0, :cond_0

    const/4 p0, 0x1

    return p0

    :cond_0
    const/4 p0, 0x0

    return p0
.end method

.method public static isDefaultIme(Landroid/content/Context;Ljava/lang/String;)Z
    .locals 0

    if-eqz p1, :cond_0

    .line 138
    invoke-static {p0}, Lcom/kashi/imebar/phrase/KashiIme;->defaultIme(Landroid/content/Context;)Ljava/lang/String;

    move-result-object p0

    invoke-virtual {p1, p0}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result p0

    if-eqz p0, :cond_0

    const/4 p0, 0x1

    return p0

    :cond_0
    const/4 p0, 0x0

    return p0
.end method

.method public static isGboard(Landroid/content/Context;)Z
    .locals 1

    .line 131
    const-string v0, "com.google.android.inputmethod.latin"

    invoke-static {p0}, Lcom/kashi/imebar/phrase/KashiIme;->imePackage(Landroid/content/Context;)Ljava/lang/String;

    move-result-object p0

    invoke-virtual {v0, p0}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result p0

    return p0
.end method

.method static isOwnBar(Landroid/view/View;)Z
    .locals 2

    .line 401
    invoke-static {}, Lcom/kashi/imebar/phrase/KashiIme;->helper()Ljava/lang/Object;

    move-result-object v0

    const-string v1, "mMiuiBottomArea"

    invoke-static {v0, v1}, Lcom/kashi/imebar/phrase/KashiIme;->iget(Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/Object;

    move-result-object v0

    if-eq p0, v0, :cond_1

    invoke-static {}, Lcom/kashi/imebar/phrase/KashiIme;->bottomView()Landroid/view/View;

    move-result-object v0

    if-ne p0, v0, :cond_0

    goto :goto_0

    :cond_0
    const/4 p0, 0x0

    return p0

    :cond_1
    :goto_0
    const/4 p0, 0x1

    return p0
.end method

.method static synthetic lambda$fixPadding$3(Landroid/view/View;Landroid/view/WindowInsets;)Landroid/view/WindowInsets;
    .locals 0

    .line 296
    invoke-static {p1}, Lcom/kashi/imebar/phrase/KashiIme;->stripNav(Landroid/view/WindowInsets;)Landroid/view/WindowInsets;

    move-result-object p1

    invoke-virtual {p0, p1}, Landroid/view/View;->onApplyWindowInsets(Landroid/view/WindowInsets;)Landroid/view/WindowInsets;

    move-result-object p0

    return-object p0
.end method

.method static synthetic lambda$sample$2(Landroid/graphics/Bitmap;I)V
    .locals 1

    const/4 v0, 0x0

    .line 228
    sput-boolean v0, Lcom/kashi/imebar/phrase/KashiIme;->sCopying:Z

    if-nez p1, :cond_0

    .line 230
    invoke-static {p0}, Lcom/kashi/imebar/phrase/KashiIme;->dominant(Landroid/graphics/Bitmap;)I

    move-result p1

    if-eqz p1, :cond_0

    .line 231
    invoke-static {p1}, Lcom/kashi/imebar/phrase/KashiIme;->apply(I)V

    .line 233
    :cond_0
    invoke-virtual {p0}, Landroid/graphics/Bitmap;->recycle()V

    return-void
.end method

.method static synthetic lambda$static$0()V
    .locals 2

    const-wide/16 v0, 0x96

    .line 148
    invoke-static {v0, v1}, Lcom/kashi/imebar/phrase/KashiIme;->schedule(J)V

    return-void
.end method

.method static synthetic lambda$static$1()V
    .locals 3

    const-wide/16 v0, 0x50

    .line 150
    invoke-static {v0, v1}, Lcom/kashi/imebar/phrase/KashiIme;->schedule(J)V

    .line 152
    :try_start_0
    invoke-static {}, Lcom/kashi/imebar/phrase/KashiIme;->fixPadding()V
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    return-void

    :catchall_0
    move-exception v0

    .line 154
    const-string v1, "KashiPhrase"

    const-string v2, "fixPadding"

    invoke-static {v1, v2, v0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    return-void
.end method

.method static navInset(Landroid/view/View;)I
    .locals 1

    .line 322
    invoke-virtual {p0}, Landroid/view/View;->getRootWindowInsets()Landroid/view/WindowInsets;

    move-result-object p0

    if-nez p0, :cond_0

    const/4 p0, 0x0

    return p0

    .line 324
    :cond_0
    invoke-static {}, Landroid/view/WindowInsets$Type;->navigationBars()I

    move-result v0

    invoke-virtual {p0, v0}, Landroid/view/WindowInsets;->getInsetsIgnoringVisibility(I)Landroid/graphics/Insets;

    move-result-object p0

    iget p0, p0, Landroid/graphics/Insets;->bottom:I

    return p0
.end method

.method public static onBottomShown()V
    .locals 4

    .line 166
    :try_start_0
    invoke-static {}, Lcom/kashi/imebar/phrase/KashiIme;->followKeyboardColour()Z

    move-result v0

    if-nez v0, :cond_0

    return-void

    :cond_0
    const/4 v0, 0x0

    .line 167
    sput v0, Lcom/kashi/imebar/phrase/KashiIme;->sApplied:I

    .line 169
    invoke-static {}, Lcom/kashi/imebar/phrase/KashiIme;->fixPadding()V

    .line 170
    invoke-static {}, Lcom/kashi/imebar/phrase/KashiIme;->watch()V

    const-wide/16 v0, 0x3c

    .line 171
    invoke-static {v0, v1}, Lcom/kashi/imebar/phrase/KashiIme;->schedule(J)V

    .line 172
    sget-object v0, Lcom/kashi/imebar/phrase/KashiIme;->H:Landroid/os/Handler;

    new-instance v1, Lcom/kashi/imebar/phrase/KashiIme$5;

    invoke-direct {v1}, Lcom/kashi/imebar/phrase/KashiIme$5;-><init>()V

    const-wide/16 v2, 0x190

    invoke-virtual {v0, v1, v2, v3}, Landroid/os/Handler;->postDelayed(Ljava/lang/Runnable;J)Z
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    return-void

    :catchall_0
    move-exception v0

    .line 174
    const-string v1, "KashiPhrase"

    const-string v2, "onBottomShown"

    invoke-static {v1, v2, v0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    return-void
.end method

.method static remember(Landroid/view/View;II)V
    .locals 2

    .line 383
    sget-object v0, Lcom/kashi/imebar/phrase/KashiIme;->sTrimmed:Ljava/util/WeakHashMap;

    invoke-virtual {v0, p0}, Ljava/util/WeakHashMap;->containsKey(Ljava/lang/Object;)Z

    move-result v1

    if-nez v1, :cond_0

    filled-new-array {p1, p2}, [I

    move-result-object p1

    invoke-virtual {v0, p0, p1}, Ljava/util/WeakHashMap;->put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;

    :cond_0
    return-void
.end method

.method static restore(Landroid/view/View;[I)V
    .locals 5

    if-nez p0, :cond_0

    goto :goto_0

    :cond_0
    const/4 v0, 0x0

    .line 388
    aget v1, p1, v0

    const/4 v2, 0x1

    if-nez v1, :cond_1

    .line 389
    invoke-virtual {p0}, Landroid/view/View;->getPaddingLeft()I

    move-result v0

    invoke-virtual {p0}, Landroid/view/View;->getPaddingTop()I

    move-result v1

    invoke-virtual {p0}, Landroid/view/View;->getPaddingRight()I

    move-result v3

    aget p1, p1, v2

    invoke-virtual {p0, v0, v1, v3, p1}, Landroid/view/View;->setPadding(IIII)V

    return-void

    .line 391
    :cond_1
    invoke-virtual {p0}, Landroid/view/View;->getLayoutParams()Landroid/view/ViewGroup$LayoutParams;

    move-result-object v1

    if-nez v1, :cond_2

    :goto_0
    return-void

    .line 393
    :cond_2
    aget v3, p1, v0

    if-ne v3, v2, :cond_3

    instance-of v3, v1, Landroid/view/ViewGroup$MarginLayoutParams;

    if-eqz v3, :cond_3

    move-object v3, v1

    check-cast v3, Landroid/view/ViewGroup$MarginLayoutParams;

    aget v4, p1, v2

    iput v4, v3, Landroid/view/ViewGroup$MarginLayoutParams;->bottomMargin:I

    .line 394
    :cond_3
    aget v0, p1, v0

    const/4 v3, 0x2

    if-ne v0, v3, :cond_4

    aget p1, p1, v2

    iput p1, v1, Landroid/view/ViewGroup$LayoutParams;->height:I

    .line 395
    :cond_4
    invoke-virtual {p0, v1}, Landroid/view/View;->setLayoutParams(Landroid/view/ViewGroup$LayoutParams;)V

    return-void
.end method

.method static sample()V
    .locals 11

    const/4 v0, 0x0

    .line 206
    :try_start_0
    invoke-static {}, Lcom/kashi/imebar/phrase/KashiIme;->inputFrame()Landroid/view/ViewGroup;

    move-result-object v1

    .line 207
    invoke-static {}, Lcom/kashi/imebar/phrase/KashiIme;->bottomView()Landroid/view/View;

    move-result-object v2

    .line 208
    invoke-static {}, Lcom/kashi/imebar/phrase/KashiIme;->helper()Ljava/lang/Object;

    move-result-object v3

    const-string v4, "mInputMethodService"

    invoke-static {v3, v4}, Lcom/kashi/imebar/phrase/KashiIme;->iget(Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/Object;

    move-result-object v3

    if-eqz v1, :cond_5

    if-eqz v2, :cond_5

    .line 209
    instance-of v2, v3, Landroid/inputmethodservice/InputMethodService;

    if-nez v2, :cond_0

    goto/16 :goto_0

    .line 210
    :cond_0
    invoke-virtual {v1}, Landroid/view/View;->isAttachedToWindow()Z

    move-result v2

    if-eqz v2, :cond_5

    invoke-virtual {v1}, Landroid/view/View;->isShown()Z

    move-result v2

    if-eqz v2, :cond_5

    invoke-virtual {v1}, Landroid/view/View;->getWidth()I

    move-result v2

    const/16 v4, 0x8

    if-lt v2, v4, :cond_5

    invoke-virtual {v1}, Landroid/view/View;->getHeight()I

    move-result v2

    if-ge v2, v4, :cond_1

    goto :goto_0

    .line 211
    :cond_1
    sget-boolean v2, Lcom/kashi/imebar/phrase/KashiIme;->sCopying:Z

    if-eqz v2, :cond_2

    const-wide/16 v1, 0x64

    .line 212
    invoke-static {v1, v2}, Lcom/kashi/imebar/phrase/KashiIme;->schedule(J)V

    return-void

    .line 215
    :cond_2
    check-cast v3, Landroid/inputmethodservice/InputMethodService;

    invoke-virtual {v3}, Landroid/inputmethodservice/InputMethodService;->getWindow()Landroid/app/Dialog;

    move-result-object v2

    invoke-virtual {v2}, Landroid/app/Dialog;->getWindow()Landroid/view/Window;

    move-result-object v2

    if-nez v2, :cond_3

    goto :goto_0

    .line 217
    :cond_3
    invoke-virtual {v2}, Landroid/view/Window;->getDecorView()Landroid/view/View;

    move-result-object v3

    const/4 v5, 0x2

    .line 218
    new-array v6, v5, [I

    .line 219
    invoke-virtual {v1, v6}, Landroid/view/View;->getLocationInWindow([I)V

    .line 220
    aget v7, v6, v0

    invoke-static {v0, v7}, Ljava/lang/Math;->max(II)I

    move-result v7

    .line 221
    invoke-virtual {v3}, Landroid/view/View;->getWidth()I

    move-result v8

    aget v9, v6, v0

    invoke-virtual {v1}, Landroid/view/View;->getWidth()I

    move-result v10

    add-int/2addr v9, v10

    invoke-static {v8, v9}, Ljava/lang/Math;->min(II)I

    move-result v8

    const/4 v9, 0x1

    .line 222
    aget v6, v6, v9

    invoke-virtual {v1}, Landroid/view/View;->getHeight()I

    move-result v1

    add-int/2addr v6, v1

    add-int/lit8 v1, v6, -0x3

    sub-int v10, v8, v7

    if-lt v10, v4, :cond_5

    if-ltz v1, :cond_5

    sub-int/2addr v6, v9

    .line 223
    invoke-virtual {v3}, Landroid/view/View;->getHeight()I

    move-result v3

    if-le v6, v3, :cond_4

    goto :goto_0

    .line 224
    :cond_4
    new-instance v3, Landroid/graphics/Rect;

    invoke-direct {v3, v7, v1, v8, v6}, Landroid/graphics/Rect;-><init>(IIII)V

    .line 225
    invoke-virtual {v3}, Landroid/graphics/Rect;->width()I

    move-result v1

    sget-object v4, Landroid/graphics/Bitmap$Config;->ARGB_8888:Landroid/graphics/Bitmap$Config;

    invoke-static {v1, v5, v4}, Landroid/graphics/Bitmap;->createBitmap(IILandroid/graphics/Bitmap$Config;)Landroid/graphics/Bitmap;

    move-result-object v1

    .line 226
    sput-boolean v9, Lcom/kashi/imebar/phrase/KashiIme;->sCopying:Z

    .line 227
    new-instance v4, Lcom/kashi/imebar/phrase/KashiIme$4;

    invoke-direct {v4, v1}, Lcom/kashi/imebar/phrase/KashiIme$4;-><init>(Landroid/graphics/Bitmap;)V

    sget-object v5, Lcom/kashi/imebar/phrase/KashiIme;->H:Landroid/os/Handler;

    invoke-static {v2, v3, v1, v4, v5}, Landroid/view/PixelCopy;->request(Landroid/view/Window;Landroid/graphics/Rect;Landroid/graphics/Bitmap;Landroid/view/PixelCopy$OnPixelCopyFinishedListener;Landroid/os/Handler;)V
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    :cond_5
    :goto_0
    return-void

    :catchall_0
    move-exception v1

    .line 236
    sput-boolean v0, Lcom/kashi/imebar/phrase/KashiIme;->sCopying:Z

    .line 237
    const-string v0, "KashiPhrase"

    const-string v2, "sample"

    invoke-static {v0, v2, v1}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    return-void
.end method

.method static sampleLater()V
    .locals 2

    const-wide/16 v0, 0x0

    .line 179
    invoke-static {v0, v1}, Lcom/kashi/imebar/phrase/KashiIme;->schedule(J)V

    return-void
.end method

.method static varargs scall(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Class;[Ljava/lang/Object;)V
    .locals 2
    .annotation system Ldalvik/annotation/Signature;
        value = {
            "(",
            "Ljava/lang/String;",
            "Ljava/lang/String;",
            "[",
            "Ljava/lang/Class<",
            "*>;[",
            "Ljava/lang/Object;",
            ")V"
        }
    .end annotation

    .line 86
    :try_start_0
    sget-object v0, Lcom/kashi/imebar/phrase/KashiIme;->LOADER:Ljava/lang/ClassLoader;

    const/4 v1, 0x0

    invoke-static {p0, v1, v0}, Ljava/lang/Class;->forName(Ljava/lang/String;ZLjava/lang/ClassLoader;)Ljava/lang/Class;

    move-result-object p0

    invoke-virtual {p0, p1, p2}, Ljava/lang/Class;->getDeclaredMethod(Ljava/lang/String;[Ljava/lang/Class;)Ljava/lang/reflect/Method;

    move-result-object p0

    const/4 p2, 0x1

    .line 87
    invoke-virtual {p0, p2}, Ljava/lang/reflect/Method;->setAccessible(Z)V

    const/4 p2, 0x0

    .line 88
    invoke-virtual {p0, p2, p3}, Ljava/lang/reflect/Method;->invoke(Ljava/lang/Object;[Ljava/lang/Object;)Ljava/lang/Object;
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    return-void

    :catchall_0
    move-exception p0

    .line 90
    new-instance p2, Ljava/lang/StringBuilder;

    const-string p3, "call "

    invoke-direct {p2, p3}, Ljava/lang/StringBuilder;-><init>(Ljava/lang/String;)V

    invoke-virtual {p2, p1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    invoke-virtual {p2}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object p1

    const-string p2, "KashiPhrase"

    invoke-static {p2, p1, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    return-void
.end method

.method static schedule(J)V
    .locals 2

    .line 200
    sget-object v0, Lcom/kashi/imebar/phrase/KashiIme;->H:Landroid/os/Handler;

    sget-object v1, Lcom/kashi/imebar/phrase/KashiIme;->SAMPLE:Ljava/lang/Runnable;

    invoke-virtual {v0, v1}, Landroid/os/Handler;->removeCallbacks(Ljava/lang/Runnable;)V

    .line 201
    invoke-virtual {v0, v1, p0, p1}, Landroid/os/Handler;->postDelayed(Ljava/lang/Runnable;J)Z

    return-void
.end method

.method static screenBottom(Landroid/view/View;)I
    .locals 2

    const/4 v0, 0x2

    .line 347
    new-array v0, v0, [I

    .line 348
    invoke-virtual {p0, v0}, Landroid/view/View;->getLocationOnScreen([I)V

    const/4 v1, 0x1

    .line 349
    aget v0, v0, v1

    invoke-virtual {p0}, Landroid/view/View;->getHeight()I

    move-result p0

    add-int/2addr v0, p0

    return v0
.end method

.method static sget(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/Object;
    .locals 3

    const/4 v0, 0x0

    .line 56
    :try_start_0
    sget-object v1, Lcom/kashi/imebar/phrase/KashiIme;->LOADER:Ljava/lang/ClassLoader;

    const/4 v2, 0x0

    invoke-static {p0, v2, v1}, Ljava/lang/Class;->forName(Ljava/lang/String;ZLjava/lang/ClassLoader;)Ljava/lang/Class;

    move-result-object p0

    invoke-virtual {p0, p1}, Ljava/lang/Class;->getDeclaredField(Ljava/lang/String;)Ljava/lang/reflect/Field;

    move-result-object p0

    const/4 p1, 0x1

    .line 57
    invoke-virtual {p0, p1}, Ljava/lang/reflect/Field;->setAccessible(Z)V

    .line 58
    invoke-virtual {p0, v0}, Ljava/lang/reflect/Field;->get(Ljava/lang/Object;)Ljava/lang/Object;

    move-result-object p0
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    return-object p0

    :catchall_0
    return-object v0
.end method

.method static sset(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Object;)V
    .locals 2

    .line 66
    :try_start_0
    sget-object v0, Lcom/kashi/imebar/phrase/KashiIme;->LOADER:Ljava/lang/ClassLoader;

    const/4 v1, 0x0

    invoke-static {p0, v1, v0}, Ljava/lang/Class;->forName(Ljava/lang/String;ZLjava/lang/ClassLoader;)Ljava/lang/Class;

    move-result-object p0

    invoke-virtual {p0, p1}, Ljava/lang/Class;->getDeclaredField(Ljava/lang/String;)Ljava/lang/reflect/Field;

    move-result-object p0

    const/4 p1, 0x1

    .line 67
    invoke-virtual {p0, p1}, Ljava/lang/reflect/Field;->setAccessible(Z)V

    const/4 p1, 0x0

    .line 68
    invoke-virtual {p0, p1, p2}, Ljava/lang/reflect/Field;->set(Ljava/lang/Object;Ljava/lang/Object;)V
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    :catchall_0
    return-void
.end method

.method static stripNav(Landroid/view/WindowInsets;)Landroid/view/WindowInsets;
    .locals 8

    .line 411
    invoke-static {}, Lcom/kashi/imebar/phrase/KashiIme;->followKeyboardColour()Z

    move-result v0

    if-eqz v0, :cond_2

    invoke-static {}, Lcom/kashi/imebar/phrase/KashiIme;->barShown()Z

    move-result v0

    if-nez v0, :cond_0

    goto :goto_1

    .line 412
    :cond_0
    new-instance v0, Landroid/view/WindowInsets$Builder;

    invoke-direct {v0, p0}, Landroid/view/WindowInsets$Builder;-><init>(Landroid/view/WindowInsets;)V

    .line 413
    invoke-static {}, Landroid/view/WindowInsets$Type;->navigationBars()I

    move-result v1

    invoke-static {}, Landroid/view/WindowInsets$Type;->tappableElement()I

    move-result v2

    .line 414
    invoke-static {}, Landroid/view/WindowInsets$Type;->mandatorySystemGestures()I

    move-result v3

    filled-new-array {v1, v2, v3}, [I

    move-result-object v1

    const/4 v2, 0x0

    move v3, v2

    :goto_0
    const/4 v4, 0x3

    if-ge v3, v4, :cond_1

    .line 415
    aget v4, v1, v3

    .line 416
    invoke-virtual {p0, v4}, Landroid/view/WindowInsets;->getInsets(I)Landroid/graphics/Insets;

    move-result-object v5

    .line 417
    iget v6, v5, Landroid/graphics/Insets;->left:I

    iget v7, v5, Landroid/graphics/Insets;->top:I

    iget v5, v5, Landroid/graphics/Insets;->right:I

    invoke-static {v6, v7, v5, v2}, Landroid/graphics/Insets;->of(IIII)Landroid/graphics/Insets;

    move-result-object v5

    invoke-virtual {v0, v4, v5}, Landroid/view/WindowInsets$Builder;->setInsets(ILandroid/graphics/Insets;)Landroid/view/WindowInsets$Builder;

    add-int/lit8 v3, v3, 0x1

    goto :goto_0

    .line 419
    :cond_1
    invoke-static {}, Landroid/view/WindowInsets$Type;->navigationBars()I

    move-result v1

    invoke-virtual {p0, v1}, Landroid/view/WindowInsets;->getInsetsIgnoringVisibility(I)Landroid/graphics/Insets;

    move-result-object p0

    .line 420
    invoke-static {}, Landroid/view/WindowInsets$Type;->navigationBars()I

    move-result v1

    iget v3, p0, Landroid/graphics/Insets;->left:I

    iget v4, p0, Landroid/graphics/Insets;->top:I

    iget p0, p0, Landroid/graphics/Insets;->right:I

    invoke-static {v3, v4, p0, v2}, Landroid/graphics/Insets;->of(IIII)Landroid/graphics/Insets;

    move-result-object p0

    invoke-virtual {v0, v1, p0}, Landroid/view/WindowInsets$Builder;->setInsetsIgnoringVisibility(ILandroid/graphics/Insets;)Landroid/view/WindowInsets$Builder;

    .line 421
    invoke-virtual {v0}, Landroid/view/WindowInsets$Builder;->build()Landroid/view/WindowInsets;

    move-result-object p0

    :cond_2
    :goto_1
    return-object p0
.end method

.method static trim(Landroid/view/View;III)V
    .locals 10

    .line 354
    invoke-virtual {p0}, Landroid/view/View;->getVisibility()I

    move-result v0

    const/16 v1, 0x8

    if-ne v0, v1, :cond_0

    goto/16 :goto_2

    .line 355
    :cond_0
    invoke-static {p0}, Lcom/kashi/imebar/phrase/KashiIme;->screenBottom(Landroid/view/View;)I

    move-result v0

    sub-int v1, v0, p3

    .line 356
    invoke-static {v1}, Ljava/lang/Math;->abs(I)I

    move-result v2

    const/4 v3, 0x1

    if-le v2, v3, :cond_1

    add-int/2addr v0, p1

    sub-int/2addr v0, p3

    invoke-static {v0}, Ljava/lang/Math;->abs(I)I

    move-result v0

    if-le v0, v3, :cond_1

    goto/16 :goto_2

    .line 357
    :cond_1
    invoke-static {v1}, Ljava/lang/Math;->abs(I)I

    move-result v0

    const/4 v1, 0x0

    if-gt v0, v3, :cond_2

    move v0, v3

    goto :goto_0

    :cond_2
    move v0, v1

    .line 358
    :goto_0
    const-string v2, " depth "

    const-string v4, " on "

    const-string v5, "KashiPhrase"

    if-eqz v0, :cond_3

    invoke-virtual {p0}, Landroid/view/View;->getPaddingBottom()I

    move-result v6

    if-ne v6, p1, :cond_3

    .line 359
    invoke-static {p0, v1, p1}, Lcom/kashi/imebar/phrase/KashiIme;->remember(Landroid/view/View;II)V

    .line 360
    invoke-virtual {p0}, Landroid/view/View;->getPaddingLeft()I

    move-result v6

    invoke-virtual {p0}, Landroid/view/View;->getPaddingTop()I

    move-result v7

    invoke-virtual {p0}, Landroid/view/View;->getPaddingRight()I

    move-result v8

    invoke-virtual {p0, v6, v7, v8, v1}, Landroid/view/View;->setPadding(IIII)V

    .line 361
    invoke-virtual {p0}, Ljava/lang/Object;->getClass()Ljava/lang/Class;

    move-result-object v6

    invoke-virtual {v6}, Ljava/lang/Class;->getName()Ljava/lang/String;

    move-result-object v6

    new-instance v7, Ljava/lang/StringBuilder;

    const-string v8, "trim padding "

    invoke-direct {v7, v8}, Ljava/lang/StringBuilder;-><init>(Ljava/lang/String;)V

    invoke-virtual {v7, p1}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    invoke-virtual {v7, v4}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    invoke-virtual {v7, v6}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    invoke-virtual {v7, v2}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    invoke-virtual {v7, p2}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    invoke-virtual {v7}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object v6

    invoke-static {v5, v6}, Landroid/util/Log;->i(Ljava/lang/String;Ljava/lang/String;)I

    .line 363
    :cond_3
    invoke-virtual {p0}, Landroid/view/View;->getLayoutParams()Landroid/view/ViewGroup$LayoutParams;

    move-result-object v6

    if-lez p2, :cond_4

    if-nez v0, :cond_4

    .line 364
    instance-of v7, v6, Landroid/view/ViewGroup$MarginLayoutParams;

    if-eqz v7, :cond_4

    move-object v7, v6

    check-cast v7, Landroid/view/ViewGroup$MarginLayoutParams;

    iget v8, v7, Landroid/view/ViewGroup$MarginLayoutParams;->bottomMargin:I

    if-ne v8, p1, :cond_4

    .line 365
    invoke-static {p0, v3, p1}, Lcom/kashi/imebar/phrase/KashiIme;->remember(Landroid/view/View;II)V

    .line 366
    iput v1, v7, Landroid/view/ViewGroup$MarginLayoutParams;->bottomMargin:I

    .line 367
    invoke-virtual {p0, v6}, Landroid/view/View;->setLayoutParams(Landroid/view/ViewGroup$LayoutParams;)V

    .line 368
    invoke-virtual {p0}, Ljava/lang/Object;->getClass()Ljava/lang/Class;

    move-result-object v7

    invoke-virtual {v7}, Ljava/lang/Class;->getName()Ljava/lang/String;

    move-result-object v7

    new-instance v8, Ljava/lang/StringBuilder;

    const-string v9, "trim margin "

    invoke-direct {v8, v9}, Ljava/lang/StringBuilder;-><init>(Ljava/lang/String;)V

    invoke-virtual {v8, p1}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    invoke-virtual {v8, v4}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    invoke-virtual {v8, v7}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    invoke-virtual {v8, v2}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    invoke-virtual {v8, p2}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    invoke-virtual {v8}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object v7

    invoke-static {v5, v7}, Landroid/util/Log;->i(Ljava/lang/String;Ljava/lang/String;)I

    :cond_4
    if-lez p2, :cond_6

    if-eqz v0, :cond_6

    if-eqz v6, :cond_6

    .line 370
    iget v0, v6, Landroid/view/ViewGroup$LayoutParams;->height:I

    if-ne v0, p1, :cond_6

    instance-of v0, p0, Landroid/view/ViewGroup;

    if-eqz v0, :cond_5

    move-object v0, p0

    check-cast v0, Landroid/view/ViewGroup;

    invoke-virtual {v0}, Landroid/view/ViewGroup;->getChildCount()I

    move-result v0

    if-gtz v0, :cond_6

    :cond_5
    const/4 v0, 0x2

    .line 371
    invoke-static {p0, v0, p1}, Lcom/kashi/imebar/phrase/KashiIme;->remember(Landroid/view/View;II)V

    .line 372
    iput v1, v6, Landroid/view/ViewGroup$LayoutParams;->height:I

    .line 373
    invoke-virtual {p0, v6}, Landroid/view/View;->setLayoutParams(Landroid/view/ViewGroup$LayoutParams;)V

    .line 374
    invoke-virtual {p0}, Ljava/lang/Object;->getClass()Ljava/lang/Class;

    move-result-object v0

    invoke-virtual {v0}, Ljava/lang/Class;->getName()Ljava/lang/String;

    move-result-object v0

    new-instance v6, Ljava/lang/StringBuilder;

    const-string v7, "trim spacer "

    invoke-direct {v6, v7}, Ljava/lang/StringBuilder;-><init>(Ljava/lang/String;)V

    invoke-virtual {v6, p1}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    invoke-virtual {v6, v4}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    invoke-virtual {v6, v0}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    invoke-virtual {v6, v2}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    invoke-virtual {v6, p2}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    invoke-virtual {v6}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object v0

    invoke-static {v5, v0}, Landroid/util/Log;->i(Ljava/lang/String;Ljava/lang/String;)I

    :cond_6
    const/4 v0, 0x6

    if-ge p2, v0, :cond_7

    .line 376
    instance-of v0, p0, Landroid/view/ViewGroup;

    if-eqz v0, :cond_7

    .line 377
    check-cast p0, Landroid/view/ViewGroup;

    .line 378
    :goto_1
    invoke-virtual {p0}, Landroid/view/ViewGroup;->getChildCount()I

    move-result v0

    if-ge v1, v0, :cond_7

    invoke-virtual {p0, v1}, Landroid/view/ViewGroup;->getChildAt(I)Landroid/view/View;

    move-result-object v0

    add-int/lit8 v2, p2, 0x1

    invoke-static {v0, p1, v2, p3}, Lcom/kashi/imebar/phrase/KashiIme;->trim(Landroid/view/View;III)V

    add-int/lit8 v1, v1, 0x1

    goto :goto_1

    :cond_7
    :goto_2
    return-void
.end method

.method static trimKeyboardGap(Landroid/view/View;Z)V
    .locals 5

    if-eqz p1, :cond_4

    .line 332
    invoke-static {}, Lcom/kashi/imebar/phrase/KashiIme;->followKeyboardColour()Z

    move-result p1

    if-nez p1, :cond_0

    goto :goto_2

    .line 337
    :cond_0
    invoke-static {p0}, Lcom/kashi/imebar/phrase/KashiIme;->navInset(Landroid/view/View;)I

    move-result p1

    if-lez p1, :cond_3

    .line 338
    instance-of v0, p0, Landroid/view/ViewGroup;

    if-nez v0, :cond_1

    goto :goto_1

    .line 339
    :cond_1
    move-object v0, p0

    check-cast v0, Landroid/view/ViewGroup;

    const/4 v1, 0x0

    move v2, v1

    .line 340
    :goto_0
    invoke-virtual {v0}, Landroid/view/ViewGroup;->getChildCount()I

    move-result v3

    if-ge v2, v3, :cond_3

    .line 341
    invoke-virtual {v0, v2}, Landroid/view/ViewGroup;->getChildAt(I)Landroid/view/View;

    move-result-object v3

    .line 342
    invoke-static {v3}, Lcom/kashi/imebar/phrase/KashiIme;->isOwnBar(Landroid/view/View;)Z

    move-result v4

    if-nez v4, :cond_2

    invoke-static {p0}, Lcom/kashi/imebar/phrase/KashiIme;->screenBottom(Landroid/view/View;)I

    move-result v4

    invoke-static {v3, p1, v1, v4}, Lcom/kashi/imebar/phrase/KashiIme;->trim(Landroid/view/View;III)V

    :cond_2
    add-int/lit8 v2, v2, 0x1

    goto :goto_0

    :cond_3
    :goto_1
    return-void

    .line 333
    :cond_4
    :goto_2
    sget-object p0, Lcom/kashi/imebar/phrase/KashiIme;->sTrimmed:Ljava/util/WeakHashMap;

    invoke-virtual {p0}, Ljava/util/WeakHashMap;->entrySet()Ljava/util/Set;

    move-result-object p0

    invoke-interface {p0}, Ljava/util/Set;->iterator()Ljava/util/Iterator;

    move-result-object p0

    :goto_3
    invoke-interface {p0}, Ljava/util/Iterator;->hasNext()Z

    move-result p1

    if-eqz p1, :cond_5

    invoke-interface {p0}, Ljava/util/Iterator;->next()Ljava/lang/Object;

    move-result-object p1

    check-cast p1, Ljava/util/Map$Entry;

    invoke-interface {p1}, Ljava/util/Map$Entry;->getKey()Ljava/lang/Object;

    move-result-object v0

    check-cast v0, Landroid/view/View;

    invoke-interface {p1}, Ljava/util/Map$Entry;->getValue()Ljava/lang/Object;

    move-result-object p1

    check-cast p1, [I

    invoke-static {v0, p1}, Lcom/kashi/imebar/phrase/KashiIme;->restore(Landroid/view/View;[I)V

    goto :goto_3

    .line 334
    :cond_5
    sget-object p0, Lcom/kashi/imebar/phrase/KashiIme;->sTrimmed:Ljava/util/WeakHashMap;

    invoke-virtual {p0}, Ljava/util/WeakHashMap;->clear()V

    return-void
.end method

.method static watch()V
    .locals 3

    .line 183
    invoke-static {}, Lcom/kashi/imebar/phrase/KashiIme;->inputFrame()Landroid/view/ViewGroup;

    move-result-object v0

    if-nez v0, :cond_0

    goto :goto_0

    .line 185
    :cond_0
    invoke-virtual {v0}, Landroid/view/View;->getViewTreeObserver()Landroid/view/ViewTreeObserver;

    move-result-object v0

    .line 186
    sget-object v1, Lcom/kashi/imebar/phrase/KashiIme;->sObserver:Landroid/view/ViewTreeObserver;

    if-ne v0, v1, :cond_1

    invoke-virtual {v0}, Landroid/view/ViewTreeObserver;->isAlive()Z

    move-result v1

    if-eqz v1, :cond_1

    :goto_0
    return-void

    .line 187
    :cond_1
    sget-object v1, Lcom/kashi/imebar/phrase/KashiIme;->sObserver:Landroid/view/ViewTreeObserver;

    if-eqz v1, :cond_2

    invoke-virtual {v1}, Landroid/view/ViewTreeObserver;->isAlive()Z

    move-result v1

    if-eqz v1, :cond_2

    .line 189
    :try_start_0
    sget-object v1, Lcom/kashi/imebar/phrase/KashiIme;->sObserver:Landroid/view/ViewTreeObserver;

    sget-object v2, Lcom/kashi/imebar/phrase/KashiIme;->ON_DRAW:Landroid/view/ViewTreeObserver$OnDrawListener;

    invoke-virtual {v1, v2}, Landroid/view/ViewTreeObserver;->removeOnDrawListener(Landroid/view/ViewTreeObserver$OnDrawListener;)V

    .line 190
    sget-object v1, Lcom/kashi/imebar/phrase/KashiIme;->sObserver:Landroid/view/ViewTreeObserver;

    sget-object v2, Lcom/kashi/imebar/phrase/KashiIme;->ON_LAYOUT:Landroid/view/ViewTreeObserver$OnGlobalLayoutListener;

    invoke-virtual {v1, v2}, Landroid/view/ViewTreeObserver;->removeOnGlobalLayoutListener(Landroid/view/ViewTreeObserver$OnGlobalLayoutListener;)V
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    .line 194
    :catchall_0
    :cond_2
    sput-object v0, Lcom/kashi/imebar/phrase/KashiIme;->sObserver:Landroid/view/ViewTreeObserver;

    .line 195
    sget-object v1, Lcom/kashi/imebar/phrase/KashiIme;->ON_DRAW:Landroid/view/ViewTreeObserver$OnDrawListener;

    invoke-virtual {v0, v1}, Landroid/view/ViewTreeObserver;->addOnDrawListener(Landroid/view/ViewTreeObserver$OnDrawListener;)V

    .line 196
    sget-object v1, Lcom/kashi/imebar/phrase/KashiIme;->ON_LAYOUT:Landroid/view/ViewTreeObserver$OnGlobalLayoutListener;

    invoke-virtual {v0, v1}, Landroid/view/ViewTreeObserver;->addOnGlobalLayoutListener(Landroid/view/ViewTreeObserver$OnGlobalLayoutListener;)V

    return-void
.end method
