.class public final Lcom/kashi/imebar/phrase/KashiFn;
.super Ljava/lang/Object;
.source "KashiFn.java"


# static fields
.field static final CLIP:Ljava/lang/String; = "com.miui.inputmethod.MiuiClipboardManager"

.field static final ICONS:[I

.field static final MGR:Ljava/lang/String; = "com.miui.inputmethod.InputMethodBottomManager"

.field static final TAG:Ljava/lang/String; = "KashiPhrase"

.field static final TITLES:[Ljava/lang/String;

.field static final UTIL:Ljava/lang/String; = "com.miui.inputmethod.InputMethodUtil"

.field static final VALUES:[Ljava/lang/String;

.field static sLeftV:Ljava/lang/String;

.field static sRightV:Ljava/lang/String;

.field private static final sWatched:Ljava/util/Set;
    .annotation system Ldalvik/annotation/Signature;
        value = {
            "Ljava/util/Set<",
            "Landroid/view/View;",
            ">;"
        }
    .end annotation
.end field


# direct methods
.method static constructor <clinit>()V
    .locals 14

    .line 43
    const-string v11, "kashi_clear"

    const-string v12, "kashi_copypaste"

    const-string v0, "kashi_emoji"

    const-string v1, "kashi_translate"

    const-string v2, "kashi_hide"

    const-string v3, "kashi_paste"

    const-string v4, "kashi_copy"

    const-string v5, "kashi_cut"

    const-string v6, "kashi_select_all"

    const-string v7, "kashi_undo"

    const-string v8, "kashi_redo"

    const-string v9, "kashi_start"

    const-string v10, "kashi_end"

    filled-new-array/range {v0 .. v12}, [Ljava/lang/String;

    move-result-object v0

    sput-object v0, Lcom/kashi/imebar/phrase/KashiFn;->VALUES:[Ljava/lang/String;

    .line 46
    const-string v12, "Clear text"

    const-string v13, "Copy / Paste"

    const-string v1, "Emoji"

    const-string v2, "Translate"

    const-string v3, "Hide keyboard"

    const-string v4, "Paste"

    const-string v5, "Copy"

    const-string v6, "Cut"

    const-string v7, "Select all"

    const-string v8, "Undo"

    const-string v9, "Redo"

    const-string v10, "Jump to start"

    const-string v11, "Jump to end"

    filled-new-array/range {v1 .. v13}, [Ljava/lang/String;

    move-result-object v0

    sput-object v0, Lcom/kashi/imebar/phrase/KashiFn;->TITLES:[Ljava/lang/String;

    const/16 v0, 0xd

    .line 49
    new-array v0, v0, [I

    fill-array-data v0, :array_0

    sput-object v0, Lcom/kashi/imebar/phrase/KashiFn;->ICONS:[I

    .line 162
    new-instance v0, Ljava/util/WeakHashMap;

    invoke-direct {v0}, Ljava/util/WeakHashMap;-><init>()V

    .line 163
    invoke-static {v0}, Ljava/util/Collections;->newSetFromMap(Ljava/util/Map;)Ljava/util/Set;

    move-result-object v0

    sput-object v0, Lcom/kashi/imebar/phrase/KashiFn;->sWatched:Ljava/util/Set;

    return-void

    nop

    :array_0
    .array-data 4
        0x18
        0x19
        0x0
        0x1
        0x12
        0x13
        0xa
        0x10
        0x11
        0x14
        0x15
        0x16
        0x12
    .end array-data
.end method

.method private constructor <init>()V
    .locals 0

    .line 54
    invoke-direct {p0}, Ljava/lang/Object;-><init>()V

    return-void
.end method

.method public static afterFunctionChanged(Landroid/content/Context;)V
    .locals 7

    .line 121
    const-string p0, "com.miui.inputmethod.InputMethodUtil"

    const-string v0, "com.miui.inputmethod.InputMethodBottomManager"

    :try_start_0
    const-string v1, "sLeftSelectedKey"

    invoke-static {p0, v1}, Lcom/kashi/imebar/phrase/KashiIme;->sget(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/Object;

    move-result-object v1

    check-cast v1, Ljava/lang/String;

    .line 122
    const-string v2, "sRightSelectedKey"

    invoke-static {p0, v2}, Lcom/kashi/imebar/phrase/KashiIme;->sget(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/Object;

    move-result-object p0

    check-cast p0, Ljava/lang/String;

    .line 123
    const-string v2, "sLeftButton"

    invoke-static {v0, v2}, Lcom/kashi/imebar/phrase/KashiIme;->sget(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/Object;

    move-result-object v2

    check-cast v2, Landroid/view/View;

    .line 124
    const-string v3, "sRightButton"

    invoke-static {v0, v3}, Lcom/kashi/imebar/phrase/KashiIme;->sget(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/Object;

    move-result-object v3

    check-cast v3, Landroid/view/View;

    .line 125
    invoke-static {v1}, Lcom/kashi/imebar/phrase/KashiFn;->index(Ljava/lang/String;)I

    move-result v4

    const/4 v5, 0x0

    if-ltz v4, :cond_0

    move-object v4, v1

    goto :goto_0

    :cond_0
    move-object v4, v5

    :goto_0
    sput-object v4, Lcom/kashi/imebar/phrase/KashiFn;->sLeftV:Ljava/lang/String;

    .line 126
    invoke-static {p0}, Lcom/kashi/imebar/phrase/KashiFn;->index(Ljava/lang/String;)I

    move-result v4

    if-ltz v4, :cond_1

    move-object v5, p0

    :cond_1
    sput-object v5, Lcom/kashi/imebar/phrase/KashiFn;->sRightV:Ljava/lang/String;

    .line 127
    sget-object v4, Lcom/kashi/imebar/phrase/KashiFn;->sLeftV:Ljava/lang/String;

    const/high16 v5, 0x3f800000    # 1.0f

    if-eqz v4, :cond_2

    const-string v4, "sLeftLayout"

    invoke-static {v0, v4}, Lcom/kashi/imebar/phrase/KashiIme;->sget(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/Object;

    move-result-object v4

    check-cast v4, Landroid/view/View;

    const/4 v6, 0x1

    invoke-static {v1, v4, v2, v6}, Lcom/kashi/imebar/phrase/KashiFn;->setupSlot(Ljava/lang/String;Landroid/view/View;Landroid/view/View;Z)V

    goto :goto_1

    :cond_2
    if-eqz v2, :cond_3

    .line 128
    invoke-virtual {v2, v5}, Landroid/view/View;->setAlpha(F)V

    .line 129
    :cond_3
    :goto_1
    sget-object v1, Lcom/kashi/imebar/phrase/KashiFn;->sRightV:Ljava/lang/String;

    if-eqz v1, :cond_4

    const-string v1, "sRightLayout"

    invoke-static {v0, v1}, Lcom/kashi/imebar/phrase/KashiIme;->sget(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/Object;

    move-result-object v0

    check-cast v0, Landroid/view/View;

    const/4 v1, 0x0

    invoke-static {p0, v0, v3, v1}, Lcom/kashi/imebar/phrase/KashiFn;->setupSlot(Ljava/lang/String;Landroid/view/View;Landroid/view/View;Z)V

    return-void

    :cond_4
    if-eqz v3, :cond_5

    .line 130
    invoke-virtual {v3, v5}, Landroid/view/View;->setAlpha(F)V
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    :cond_5
    return-void

    :catchall_0
    move-exception p0

    .line 132
    const-string v0, "KashiPhrase"

    const-string v1, "afterFunctionChanged"

    invoke-static {v0, v1, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    return-void
.end method

.method static applyDim(Landroid/view/View;Z)V
    .locals 2

    if-eqz p1, :cond_0

    .line 179
    :try_start_0
    sget-object p1, Lcom/kashi/imebar/phrase/KashiFn;->sLeftV:Ljava/lang/String;

    goto :goto_0

    :cond_0
    sget-object p1, Lcom/kashi/imebar/phrase/KashiFn;->sRightV:Ljava/lang/String;

    .line 180
    :goto_0
    const-string v0, "kashi_copypaste"

    invoke-virtual {v0, p1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v0

    if-eqz v0, :cond_2

    .line 182
    invoke-static {}, Lcom/kashi/imebar/phrase/KashiFn;->ims()Landroid/inputmethodservice/InputMethodService;

    move-result-object v0

    invoke-static {v0}, Lcom/kashi/imebar/phrase/KashiCopyPaste;->check(Landroid/inputmethodservice/InputMethodService;)V

    .line 183
    invoke-virtual {p0}, Landroid/view/View;->getBackground()Landroid/graphics/drawable/Drawable;

    move-result-object v0

    instance-of v0, v0, Lcom/kashi/imebar/phrase/KashiLineIcon;

    if-eqz v0, :cond_2

    .line 184
    invoke-virtual {p0}, Landroid/view/View;->getBackground()Landroid/graphics/drawable/Drawable;

    move-result-object v0

    check-cast v0, Lcom/kashi/imebar/phrase/KashiLineIcon;

    invoke-static {}, Lcom/kashi/imebar/phrase/KashiFn;->ims()Landroid/inputmethodservice/InputMethodService;

    move-result-object v1

    invoke-static {v1}, Lcom/kashi/imebar/phrase/KashiCopyPaste;->pasteMode(Landroid/content/Context;)Z

    move-result v1

    if-eqz v1, :cond_1

    const/4 v1, 0x1

    goto :goto_1

    :cond_1
    const/16 v1, 0x12

    :goto_1
    invoke-virtual {v0, v1}, Lcom/kashi/imebar/phrase/KashiLineIcon;->setType(I)V

    :cond_2
    if-eqz p1, :cond_3

    .line 188
    invoke-static {p1}, Lcom/kashi/imebar/phrase/KashiFn;->usableNow(Ljava/lang/String;)Z

    move-result p1

    if-nez p1, :cond_3

    const p1, 0x3ea3d70a    # 0.32f

    goto :goto_2

    :cond_3
    const/high16 p1, 0x3f800000    # 1.0f

    .line 189
    :goto_2
    invoke-virtual {p0}, Landroid/view/View;->getAlpha()F

    move-result v0

    cmpl-float v0, v0, p1

    if-eqz v0, :cond_4

    invoke-virtual {p0, p1}, Landroid/view/View;->setAlpha(F)V
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    :catchall_0
    :cond_4
    return-void
.end method

.method static available(Ljava/lang/String;)Z
    .locals 4

    .line 70
    invoke-static {}, Lcom/kashi/imebar/phrase/KashiFn;->ims()Landroid/inputmethodservice/InputMethodService;

    move-result-object v0

    .line 71
    invoke-virtual {p0}, Ljava/lang/String;->hashCode()I

    const-string v1, "kashi_emoji"

    invoke-virtual {p0, v1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v1

    const/4 v2, 0x0

    const/4 v3, 0x1

    if-nez v1, :cond_2

    const-string v1, "kashi_translate"

    invoke-virtual {p0, v1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result p0

    if-nez p0, :cond_0

    return v3

    :cond_0
    if-eqz v0, :cond_1

    .line 75
    const-string p0, "com.google.android.apps.inputmethod.libs.translate.ITranslateUiExtension"

    invoke-static {v0, p0}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->canOpenExtension(Landroid/inputmethodservice/InputMethodService;Ljava/lang/String;)Z

    move-result p0

    if-eqz p0, :cond_1

    return v3

    :cond_1
    return v2

    :cond_2
    if-eqz v0, :cond_3

    .line 73
    invoke-static {v0}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->isGboard(Landroid/inputmethodservice/InputMethodService;)Z

    move-result p0

    if-eqz p0, :cond_3

    sget p0, Landroid/os/Build$VERSION;->SDK_INT:I

    const/16 v0, 0x22

    if-lt p0, v0, :cond_3

    return v3

    :cond_3
    return v2
.end method

.method static clear(Landroid/view/inputmethod/InputConnection;)V
    .locals 2

    .line 522
    invoke-static {p0}, Lcom/kashi/imebar/phrase/KashiFn;->fieldLength(Landroid/view/inputmethod/InputConnection;)I

    move-result v0

    if-eqz p0, :cond_1

    if-gtz v0, :cond_0

    goto :goto_0

    .line 524
    :cond_0
    invoke-interface {p0}, Landroid/view/inputmethod/InputConnection;->beginBatchEdit()Z

    const/4 v1, 0x0

    .line 525
    invoke-interface {p0, v1, v0}, Landroid/view/inputmethod/InputConnection;->setSelection(II)Z

    .line 526
    const-string v0, ""

    const/4 v1, 0x1

    invoke-interface {p0, v0, v1}, Landroid/view/inputmethod/InputConnection;->commitText(Ljava/lang/CharSequence;I)Z

    .line 527
    invoke-interface {p0}, Landroid/view/inputmethod/InputConnection;->endBatchEdit()Z

    :cond_1
    :goto_0
    return-void
.end method

.method static copyOrCut(Landroid/inputmethodservice/InputMethodService;Landroid/view/inputmethod/InputConnection;Z)V
    .locals 1

    if-nez p1, :cond_0

    return-void

    .line 534
    :cond_0
    new-instance v0, Lcom/kashi/imebar/phrase/KashiFn$0;

    invoke-direct {v0, p0, p1, p2}, Lcom/kashi/imebar/phrase/KashiFn$0;-><init>(Landroid/inputmethodservice/InputMethodService;Landroid/view/inputmethod/InputConnection;Z)V

    invoke-static {p0, p1, p2, v0}, Lcom/kashi/imebar/phrase/KashiCopyPaste;->copyOrCut(Landroid/inputmethodservice/InputMethodService;Landroid/view/inputmethod/InputConnection;ZLjava/lang/Runnable;)V

    return-void
.end method

.method public static extendFunctionList(Landroid/content/Context;)V
    .locals 11

    .line 87
    const-string v0, "KashiPhrase"

    const-string v1, "com.miui.inputmethod.InputMethodUtil"

    :try_start_0
    const-string v2, "sBottomValueList"

    invoke-static {v1, v2}, Lcom/kashi/imebar/phrase/KashiIme;->sget(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/Object;

    move-result-object v2

    check-cast v2, Ljava/util/List;

    .line 88
    const-string v3, "sFunctionTitleList"

    invoke-static {v1, v3}, Lcom/kashi/imebar/phrase/KashiIme;->sget(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/Object;

    move-result-object v1

    check-cast v1, Ljava/util/List;

    if-eqz v2, :cond_6

    if-nez v1, :cond_0

    goto/16 :goto_5

    .line 91
    :cond_0
    sget-object v3, Lcom/kashi/imebar/phrase/KashiFn;->VALUES:[Ljava/lang/String;

    array-length v4, v3

    const/4 v5, 0x0

    move v6, v5

    :goto_0
    if-ge v6, v4, :cond_1

    aget-object v7, v3, v6

    invoke-interface {v2, v7}, Ljava/util/List;->remove(Ljava/lang/Object;)Z

    add-int/lit8 v6, v6, 0x1

    goto :goto_0

    .line 92
    :cond_1
    sget-object v3, Lcom/kashi/imebar/phrase/KashiFn;->TITLES:[Ljava/lang/String;

    array-length v4, v3

    move v6, v5

    :goto_1
    if-ge v6, v4, :cond_3

    aget-object v7, v3, v6

    invoke-static {v7}, Lcom/kashi/imebar/phrase/KashiStr;->all(Ljava/lang/String;)[Ljava/lang/String;

    move-result-object v7

    array-length v8, v7

    move v9, v5

    :goto_2
    if-ge v9, v8, :cond_2

    aget-object v10, v7, v9

    invoke-interface {v1, v10}, Ljava/util/List;->remove(Ljava/lang/Object;)Z

    add-int/lit8 v9, v9, 0x1

    goto :goto_2

    :cond_2
    add-int/lit8 v6, v6, 0x1

    goto :goto_1

    .line 94
    :cond_3
    invoke-interface {v2}, Ljava/util/List;->size()I

    move-result v3

    invoke-interface {v1}, Ljava/util/List;->size()I

    move-result v4

    if-eq v3, v4, :cond_4

    .line 95
    invoke-interface {v2}, Ljava/util/List;->size()I

    move-result p0

    invoke-interface {v1}, Ljava/util/List;->size()I

    move-result v1

    new-instance v2, Ljava/lang/StringBuilder;

    invoke-direct {v2}, Ljava/lang/StringBuilder;-><init>()V

    const-string v3, "function lists differ ("

    invoke-virtual {v2, v3}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    invoke-virtual {v2, p0}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    const-string p0, "/"

    invoke-virtual {v2, p0}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    invoke-virtual {v2, v1}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    const-string p0, "), not extending"

    invoke-virtual {v2, p0}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    invoke-virtual {v2}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object p0

    invoke-static {v0, p0}, Landroid/util/Log;->w(Ljava/lang/String;Ljava/lang/String;)I

    return-void

    .line 98
    :cond_4
    :goto_3
    sget-object v3, Lcom/kashi/imebar/phrase/KashiFn;->VALUES:[Ljava/lang/String;

    array-length v4, v3

    if-ge v5, v4, :cond_6

    .line 99
    aget-object v4, v3, v5

    invoke-static {v4}, Lcom/kashi/imebar/phrase/KashiFn;->available(Ljava/lang/String;)Z

    move-result v4

    if-nez v4, :cond_5

    goto :goto_4

    .line 100
    :cond_5
    aget-object v3, v3, v5

    invoke-interface {v2, v3}, Ljava/util/List;->add(Ljava/lang/Object;)Z

    .line 101
    sget-object v3, Lcom/kashi/imebar/phrase/KashiFn;->TITLES:[Ljava/lang/String;

    aget-object v3, v3, v5

    invoke-static {p0, v3}, Lcom/kashi/imebar/phrase/KashiStr;->t(Landroid/content/Context;Ljava/lang/String;)Ljava/lang/String;

    move-result-object v3

    invoke-interface {v1, v3}, Ljava/util/List;->add(Ljava/lang/Object;)Z
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    :goto_4
    add-int/lit8 v5, v5, 0x1

    goto :goto_3

    :cond_6
    :goto_5
    return-void

    :catchall_0
    move-exception p0

    .line 104
    const-string v1, "extendFunctionList"

    invoke-static {v0, v1, p0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    return-void
.end method

.method static fieldLength(Landroid/view/inputmethod/InputConnection;)I
    .locals 3

    if-nez p0, :cond_0

    const/4 p0, -0x1

    return p0

    .line 514
    :cond_0
    new-instance v0, Landroid/view/inputmethod/ExtractedTextRequest;

    invoke-direct {v0}, Landroid/view/inputmethod/ExtractedTextRequest;-><init>()V

    const/4 v1, 0x0

    invoke-interface {p0, v0, v1}, Landroid/view/inputmethod/InputConnection;->getExtractedText(Landroid/view/inputmethod/ExtractedTextRequest;I)Landroid/view/inputmethod/ExtractedText;

    move-result-object v0

    if-eqz v0, :cond_1

    .line 515
    iget-object v2, v0, Landroid/view/inputmethod/ExtractedText;->text:Ljava/lang/CharSequence;

    if-eqz v2, :cond_1

    iget-object p0, v0, Landroid/view/inputmethod/ExtractedText;->text:Ljava/lang/CharSequence;

    invoke-interface {p0}, Ljava/lang/CharSequence;->length()I

    move-result p0

    iget v0, v0, Landroid/view/inputmethod/ExtractedText;->startOffset:I

    invoke-static {v1, v0}, Ljava/lang/Math;->max(II)I

    move-result v0

    add-int/2addr p0, v0

    return p0

    :cond_1
    const v0, 0x186a0

    .line 516
    invoke-interface {p0, v0, v1}, Landroid/view/inputmethod/InputConnection;->getTextBeforeCursor(II)Ljava/lang/CharSequence;

    move-result-object v2

    .line 517
    invoke-interface {p0, v0, v1}, Landroid/view/inputmethod/InputConnection;->getTextAfterCursor(II)Ljava/lang/CharSequence;

    move-result-object p0

    if-nez v2, :cond_2

    move v0, v1

    goto :goto_0

    .line 518
    :cond_2
    invoke-interface {v2}, Ljava/lang/CharSequence;->length()I

    move-result v0

    :goto_0
    if-nez p0, :cond_3

    goto :goto_1

    :cond_3
    invoke-interface {p0}, Ljava/lang/CharSequence;->length()I

    move-result v1

    :goto_1
    add-int/2addr v0, v1

    return v0
.end method

.method public static filterLeft(Ljava/lang/String;Landroid/content/Context;)Ljava/lang/String;
    .locals 0

    .line 110
    invoke-static {p0}, Lcom/kashi/imebar/phrase/KashiFn;->index(Ljava/lang/String;)I

    move-result p1

    if-ltz p1, :cond_0

    invoke-static {p0}, Lcom/kashi/imebar/phrase/KashiFn;->available(Ljava/lang/String;)Z

    move-result p1

    if-nez p1, :cond_0

    const-string p0, "switch_input_method"

    :cond_0
    return-object p0
.end method

.method public static filterRight(Ljava/lang/String;Landroid/content/Context;)Ljava/lang/String;
    .locals 0

    .line 115
    invoke-static {p0}, Lcom/kashi/imebar/phrase/KashiFn;->index(Ljava/lang/String;)I

    move-result p1

    if-ltz p1, :cond_0

    invoke-static {p0}, Lcom/kashi/imebar/phrase/KashiFn;->available(Ljava/lang/String;)Z

    move-result p1

    if-nez p1, :cond_0

    const-string p0, "clipboard_phrase"

    :cond_0
    return-object p0
.end method

.method public static fitFunctionList(Landroid/widget/ListView;Ljava/lang/Object;)V
    .locals 28

    move-object/from16 v1, p0

    move-object/from16 v0, p1

    .line 246
    const-string v2, "com.miui.inputmethod.InputMethodUtil"

    :try_start_0
    invoke-virtual {v1}, Landroid/widget/ListView;->getContext()Landroid/content/Context;

    move-result-object v4

    .line 247
    sget-object v5, Ljava/lang/Boolean;->TRUE:Ljava/lang/Boolean;

    const-string v6, "mIsLeft"

    invoke-static {v0, v6}, Lcom/kashi/imebar/phrase/KashiIme;->iget(Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/Object;

    move-result-object v6

    invoke-virtual {v5, v6}, Ljava/lang/Boolean;->equals(Ljava/lang/Object;)Z

    move-result v5

    .line 248
    const-string v6, "sBottomValueList"

    invoke-static {v2, v6}, Lcom/kashi/imebar/phrase/KashiIme;->sget(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/Object;

    move-result-object v6

    check-cast v6, Ljava/util/List;

    .line 249
    const-string v7, "sFunctionTitleList"

    invoke-static {v2, v7}, Lcom/kashi/imebar/phrase/KashiIme;->sget(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/Object;

    move-result-object v7

    check-cast v7, Ljava/util/List;

    .line 250
    const-string v8, "sFunctionIconBlackArray"

    invoke-static {v2, v8}, Lcom/kashi/imebar/phrase/KashiIme;->sget(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/Object;

    move-result-object v8

    check-cast v8, Landroid/content/res/TypedArray;

    .line 251
    const-string v9, "sFunctionIconBlueArray"

    invoke-static {v2, v9}, Lcom/kashi/imebar/phrase/KashiIme;->sget(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/Object;

    move-result-object v9

    check-cast v9, Landroid/content/res/TypedArray;

    if-eqz v5, :cond_0

    .line 252
    const-string v10, "sLeftSelectedKey"

    goto :goto_0

    :cond_0
    const-string v10, "sRightSelectedKey"

    :goto_0
    invoke-static {v2, v10}, Lcom/kashi/imebar/phrase/KashiIme;->sget(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/Object;

    move-result-object v2

    check-cast v2, Ljava/lang/String;

    if-eqz v6, :cond_9

    if-eqz v7, :cond_9

    .line 253
    invoke-virtual {v1}, Landroid/widget/ListView;->getParent()Landroid/view/ViewParent;

    move-result-object v10

    instance-of v10, v10, Landroid/view/ViewGroup;

    if-nez v10, :cond_1

    goto/16 :goto_6

    .line 254
    :cond_1
    invoke-virtual {v1}, Landroid/widget/ListView;->getParent()Landroid/view/ViewParent;

    move-result-object v10

    check-cast v10, Landroid/view/ViewGroup;

    .line 255
    invoke-virtual {v4}, Landroid/content/Context;->getResources()Landroid/content/res/Resources;

    move-result-object v11

    invoke-virtual {v11}, Landroid/content/res/Resources;->getDisplayMetrics()Landroid/util/DisplayMetrics;

    move-result-object v11

    iget v11, v11, Landroid/util/DisplayMetrics;->density:F

    .line 257
    new-instance v12, Landroid/widget/LinearLayout;

    invoke-direct {v12, v4}, Landroid/widget/LinearLayout;-><init>(Landroid/content/Context;)V

    const/4 v13, 0x1

    .line 258
    invoke-virtual {v12, v13}, Landroid/widget/LinearLayout;->setOrientation(I)V

    const/high16 v14, 0x41000000    # 8.0f

    mul-float/2addr v14, v11

    .line 259
    invoke-static {v14}, Ljava/lang/Math;->round(F)I

    move-result v15

    const/high16 v16, 0x40c00000    # 6.0f

    mul-float v16, v16, v11

    invoke-static/range {v16 .. v16}, Ljava/lang/Math;->round(F)I

    move-result v13

    invoke-static {v14}, Ljava/lang/Math;->round(F)I

    move-result v3

    const/high16 v18, 0x41200000    # 10.0f

    mul-float v18, v18, v11

    move-object/from16 v19, v8

    invoke-static/range {v18 .. v18}, Ljava/lang/Math;->round(F)I

    move-result v8

    invoke-virtual {v12, v15, v13, v3, v8}, Landroid/widget/LinearLayout;->setPadding(IIII)V

    .line 261
    invoke-interface {v6}, Ljava/util/List;->size()I

    move-result v3

    invoke-interface {v7}, Ljava/util/List;->size()I

    move-result v8

    invoke-static {v3, v8}, Ljava/lang/Math;->min(II)I

    move-result v3

    const/4 v8, 0x0

    const/4 v13, 0x0

    :goto_1
    const/high16 v18, 0x41800000    # 16.0f

    if-ge v13, v3, :cond_5

    .line 264
    rem-int/lit8 v20, v13, 0x4

    if-nez v20, :cond_2

    .line 265
    new-instance v8, Landroid/widget/LinearLayout;

    invoke-direct {v8, v4}, Landroid/widget/LinearLayout;-><init>(Landroid/content/Context;)V

    const/4 v15, 0x0

    .line 266
    invoke-virtual {v8, v15}, Landroid/widget/LinearLayout;->setOrientation(I)V

    .line 267
    new-instance v15, Landroid/widget/LinearLayout$LayoutParams;

    move/from16 v21, v3

    move-object/from16 v22, v9

    const/4 v3, -0x2

    const/4 v9, -0x1

    invoke-direct {v15, v9, v3}, Landroid/widget/LinearLayout$LayoutParams;-><init>(II)V

    invoke-virtual {v12, v8, v15}, Landroid/widget/LinearLayout;->addView(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V

    goto :goto_2

    :cond_2
    move/from16 v21, v3

    move-object/from16 v22, v9

    .line 271
    :goto_2
    invoke-interface {v6, v13}, Ljava/util/List;->get(I)Ljava/lang/Object;

    move-result-object v3

    check-cast v3, Ljava/lang/String;

    .line 272
    invoke-virtual {v3, v2}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v9

    .line 273
    new-instance v15, Landroid/widget/LinearLayout;

    invoke-direct {v15, v4}, Landroid/widget/LinearLayout;-><init>(Landroid/content/Context;)V

    move-object/from16 v23, v2

    const/4 v2, 0x1

    .line 274
    invoke-virtual {v15, v2}, Landroid/widget/LinearLayout;->setOrientation(I)V

    const/16 v2, 0x11

    .line 275
    invoke-virtual {v15, v2}, Landroid/widget/LinearLayout;->setGravity(I)V

    const/high16 v24, 0x42900000    # 72.0f

    mul-float v24, v24, v11

    .line 276
    invoke-static/range {v24 .. v24}, Ljava/lang/Math;->round(F)I

    move-result v2

    invoke-virtual {v15, v2}, Landroid/widget/LinearLayout;->setMinimumHeight(I)V

    const/high16 v2, 0x40800000    # 4.0f

    mul-float/2addr v2, v11

    move/from16 v24, v2

    .line 277
    invoke-static/range {v24 .. v24}, Ljava/lang/Math;->round(F)I

    move-result v2

    move-object/from16 v25, v6

    invoke-static {v14}, Ljava/lang/Math;->round(F)I

    move-result v6

    move/from16 v26, v11

    invoke-static/range {v24 .. v24}, Ljava/lang/Math;->round(F)I

    move-result v11

    move/from16 v24, v14

    invoke-static/range {v16 .. v16}, Ljava/lang/Math;->round(F)I

    move-result v14

    invoke-virtual {v15, v2, v6, v11, v14}, Landroid/widget/LinearLayout;->setPadding(IIII)V

    .line 278
    new-instance v2, Landroid/graphics/drawable/GradientDrawable;

    invoke-direct {v2}, Landroid/graphics/drawable/GradientDrawable;-><init>()V

    mul-float v11, v26, v18

    .line 279
    invoke-virtual {v2, v11}, Landroid/graphics/drawable/GradientDrawable;->setCornerRadius(F)V

    if-eqz v9, :cond_3

    .line 281
    const-string v6, "input_method_bottom_function_check_item_background"

    const v14, 0x2e0d84ff

    invoke-static {v1, v6, v14}, Lcom/kashi/imebar/phrase/KashiFn;->resColor(Landroid/view/View;Ljava/lang/String;I)I

    move-result v6

    goto :goto_3

    :cond_3
    const/4 v6, 0x0

    :goto_3
    invoke-virtual {v2, v6}, Landroid/graphics/drawable/GradientDrawable;->setColor(I)V

    .line 282
    new-instance v6, Landroid/graphics/drawable/GradientDrawable;

    invoke-direct {v6}, Landroid/graphics/drawable/GradientDrawable;-><init>()V

    .line 283
    invoke-virtual {v6, v11}, Landroid/graphics/drawable/GradientDrawable;->setCornerRadius(F)V

    const/4 v11, -0x1

    .line 284
    invoke-virtual {v6, v11}, Landroid/graphics/drawable/GradientDrawable;->setColor(I)V

    .line 285
    new-instance v11, Landroid/graphics/drawable/RippleDrawable;

    const-string v14, "input_method_list_view_background_pressed"

    move-object/from16 v27, v12

    const v12, 0x22888888

    .line 287
    invoke-static {v1, v14, v12}, Lcom/kashi/imebar/phrase/KashiFn;->resColor(Landroid/view/View;Ljava/lang/String;I)I

    move-result v12

    .line 286
    invoke-static {v12}, Landroid/content/res/ColorStateList;->valueOf(I)Landroid/content/res/ColorStateList;

    move-result-object v12

    invoke-direct {v11, v12, v2, v6}, Landroid/graphics/drawable/RippleDrawable;-><init>(Landroid/content/res/ColorStateList;Landroid/graphics/drawable/Drawable;Landroid/graphics/drawable/Drawable;)V

    .line 285
    invoke-virtual {v15, v11}, Landroid/widget/LinearLayout;->setBackground(Landroid/graphics/drawable/Drawable;)V

    .line 289
    new-instance v2, Landroid/widget/ImageView;

    invoke-direct {v2, v4}, Landroid/widget/ImageView;-><init>(Landroid/content/Context;)V

    if-eqz v9, :cond_4

    move-object/from16 v6, v22

    goto :goto_4

    :cond_4
    move-object/from16 v6, v19

    .line 290
    :goto_4
    invoke-static {v2, v6, v13, v9}, Lcom/kashi/imebar/phrase/KashiFn;->setListIcon(Landroid/widget/ImageView;Landroid/content/res/TypedArray;IZ)V

    .line 291
    new-instance v6, Landroid/widget/LinearLayout$LayoutParams;

    const/high16 v11, 0x41e00000    # 28.0f

    mul-float v11, v11, v26

    .line 292
    invoke-static {v11}, Ljava/lang/Math;->round(F)I

    move-result v12

    invoke-static {v11}, Ljava/lang/Math;->round(F)I

    move-result v11

    invoke-direct {v6, v12, v11}, Landroid/widget/LinearLayout$LayoutParams;-><init>(II)V

    .line 291
    invoke-virtual {v15, v2, v6}, Landroid/widget/LinearLayout;->addView(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V

    .line 293
    sget-object v6, Landroid/widget/ImageView$ScaleType;->FIT_CENTER:Landroid/widget/ImageView$ScaleType;

    invoke-virtual {v2, v6}, Landroid/widget/ImageView;->setScaleType(Landroid/widget/ImageView$ScaleType;)V

    .line 295
    new-instance v2, Landroid/widget/TextView;

    invoke-direct {v2, v4}, Landroid/widget/TextView;-><init>(Landroid/content/Context;)V

    .line 296
    invoke-interface {v7, v13}, Ljava/util/List;->get(I)Ljava/lang/Object;

    move-result-object v6

    check-cast v6, Ljava/lang/CharSequence;

    invoke-virtual {v2, v6}, Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V

    const/high16 v6, 0x41400000    # 12.0f

    .line 297
    invoke-virtual {v2, v6}, Landroid/widget/TextView;->setTextSize(F)V

    const/16 v6, 0x11

    .line 298
    invoke-virtual {v2, v6}, Landroid/widget/TextView;->setGravity(I)V

    const/4 v6, 0x2

    .line 299
    invoke-virtual {v2, v6}, Landroid/widget/TextView;->setMaxLines(I)V

    .line 300
    sget-object v6, Landroid/text/TextUtils$TruncateAt;->END:Landroid/text/TextUtils$TruncateAt;

    invoke-virtual {v2, v6}, Landroid/widget/TextView;->setEllipsize(Landroid/text/TextUtils$TruncateAt;)V

    .line 301
    invoke-static {v1, v9}, Lcom/kashi/imebar/phrase/KashiFn;->listColor(Landroid/view/View;Z)I

    move-result v6

    invoke-virtual {v2, v6}, Landroid/widget/TextView;->setTextColor(I)V

    .line 302
    new-instance v6, Landroid/widget/LinearLayout$LayoutParams;

    const/4 v9, -0x2

    const/4 v11, -0x1

    invoke-direct {v6, v11, v9}, Landroid/widget/LinearLayout$LayoutParams;-><init>(II)V

    .line 305
    invoke-static/range {v16 .. v16}, Ljava/lang/Math;->round(F)I

    move-result v9

    iput v9, v6, Landroid/widget/LinearLayout$LayoutParams;->topMargin:I

    .line 306
    invoke-virtual {v15, v2, v6}, Landroid/widget/LinearLayout;->addView(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V

    .line 308
    invoke-interface {v7, v13}, Ljava/util/List;->get(I)Ljava/lang/Object;

    move-result-object v2

    check-cast v2, Ljava/lang/CharSequence;

    invoke-virtual {v15, v2}, Landroid/widget/LinearLayout;->setContentDescription(Ljava/lang/CharSequence;)V

    .line 309
    new-instance v2, Lcom/kashi/imebar/phrase/KashiFn$3;

    invoke-direct {v2, v4, v3, v5, v0}, Lcom/kashi/imebar/phrase/KashiFn$3;-><init>(Landroid/content/Context;Ljava/lang/String;ZLjava/lang/Object;)V

    invoke-virtual {v15, v2}, Landroid/widget/LinearLayout;->setOnClickListener(Landroid/view/View$OnClickListener;)V

    .line 315
    new-instance v2, Landroid/widget/LinearLayout$LayoutParams;

    const/high16 v3, 0x3f800000    # 1.0f

    const/4 v6, 0x0

    const/4 v9, -0x2

    invoke-direct {v2, v6, v9, v3}, Landroid/widget/LinearLayout$LayoutParams;-><init>(IIF)V

    const/high16 v3, 0x40000000    # 2.0f

    mul-float v11, v26, v3

    .line 317
    invoke-static {v11}, Ljava/lang/Math;->round(F)I

    move-result v3

    invoke-static {v11}, Ljava/lang/Math;->round(F)I

    move-result v6

    invoke-static {v11}, Ljava/lang/Math;->round(F)I

    move-result v9

    invoke-static {v11}, Ljava/lang/Math;->round(F)I

    move-result v11

    invoke-virtual {v2, v3, v6, v9, v11}, Landroid/widget/LinearLayout$LayoutParams;->setMargins(IIII)V

    .line 318
    invoke-virtual {v8, v15, v2}, Landroid/widget/LinearLayout;->addView(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V

    add-int/lit8 v13, v13, 0x1

    move/from16 v3, v21

    move-object/from16 v9, v22

    move-object/from16 v2, v23

    move/from16 v14, v24

    move-object/from16 v6, v25

    move/from16 v11, v26

    move-object/from16 v12, v27

    goto/16 :goto_1

    :cond_5
    move/from16 v26, v11

    move-object/from16 v27, v12

    if-eqz v8, :cond_6

    .line 322
    invoke-virtual {v8}, Landroid/widget/LinearLayout;->getChildCount()I

    move-result v0

    :goto_5
    const/4 v2, 0x4

    if-ge v0, v2, :cond_6

    .line 323
    new-instance v2, Landroid/view/View;

    invoke-direct {v2, v4}, Landroid/view/View;-><init>(Landroid/content/Context;)V

    new-instance v3, Landroid/widget/LinearLayout$LayoutParams;

    const/high16 v5, 0x3f800000    # 1.0f

    const/4 v6, 0x1

    const/4 v15, 0x0

    invoke-direct {v3, v15, v6, v5}, Landroid/widget/LinearLayout$LayoutParams;-><init>(IIF)V

    invoke-virtual {v8, v2, v3}, Landroid/widget/LinearLayout;->addView(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V

    add-int/lit8 v0, v0, 0x1

    goto :goto_5

    .line 328
    :cond_6
    invoke-virtual {v10}, Landroid/view/ViewGroup;->getLayoutParams()Landroid/view/ViewGroup$LayoutParams;

    move-result-object v0

    if-eqz v0, :cond_8

    const/4 v11, -0x1

    .line 330
    iput v11, v0, Landroid/view/ViewGroup$LayoutParams;->width:I

    .line 331
    instance-of v2, v0, Landroid/view/ViewGroup$MarginLayoutParams;

    if-eqz v2, :cond_7

    .line 332
    move-object v2, v0

    check-cast v2, Landroid/view/ViewGroup$MarginLayoutParams;

    mul-float v11, v26, v18

    .line 333
    invoke-static {v11}, Ljava/lang/Math;->round(F)I

    move-result v3

    .line 334
    iget v4, v2, Landroid/view/ViewGroup$MarginLayoutParams;->leftMargin:I

    invoke-static {v4, v3}, Ljava/lang/Math;->max(II)I

    move-result v4

    iput v4, v2, Landroid/view/ViewGroup$MarginLayoutParams;->leftMargin:I

    .line 335
    iget v4, v2, Landroid/view/ViewGroup$MarginLayoutParams;->rightMargin:I

    invoke-static {v4, v3}, Ljava/lang/Math;->max(II)I

    move-result v3

    iput v3, v2, Landroid/view/ViewGroup$MarginLayoutParams;->rightMargin:I

    .line 337
    :cond_7
    invoke-virtual {v10, v0}, Landroid/view/ViewGroup;->setLayoutParams(Landroid/view/ViewGroup$LayoutParams;)V

    .line 339
    :cond_8
    invoke-virtual {v10, v1}, Landroid/view/ViewGroup;->indexOfChild(Landroid/view/View;)I

    move-result v0

    const/16 v17, 0x1

    add-int/lit8 v0, v0, 0x1

    new-instance v2, Landroid/widget/LinearLayout$LayoutParams;

    const/4 v9, -0x2

    const/4 v11, -0x1

    invoke-direct {v2, v11, v9}, Landroid/widget/LinearLayout$LayoutParams;-><init>(II)V

    move-object/from16 v3, v27

    invoke-virtual {v10, v3, v0, v2}, Landroid/view/ViewGroup;->addView(Landroid/view/View;ILandroid/view/ViewGroup$LayoutParams;)V

    const/16 v0, 0x8

    .line 342
    invoke-virtual {v1, v0}, Landroid/widget/ListView;->setVisibility(I)V
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    :cond_9
    :goto_6
    return-void

    :catchall_0
    move-exception v0

    .line 344
    const-string v2, "KashiPhrase"

    const-string v3, "function grid"

    invoke-static {v2, v3, v0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    const/4 v15, 0x0

    .line 345
    invoke-virtual {v1, v15}, Landroid/widget/ListView;->setVisibility(I)V

    return-void
.end method

.method static ims()Landroid/inputmethodservice/InputMethodService;
    .locals 2

    .line 64
    invoke-static {}, Lcom/kashi/imebar/phrase/KashiIme;->helper()Ljava/lang/Object;

    move-result-object v0

    const-string v1, "mInputMethodService"

    invoke-static {v0, v1}, Lcom/kashi/imebar/phrase/KashiIme;->iget(Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/Object;

    move-result-object v0

    .line 65
    instance-of v1, v0, Landroid/inputmethodservice/InputMethodService;

    if-eqz v1, :cond_0

    check-cast v0, Landroid/inputmethodservice/InputMethodService;

    return-object v0

    :cond_0
    const/4 v0, 0x0

    return-object v0
.end method

.method static index(Ljava/lang/String;)I
    .locals 4

    const/4 v0, -0x1

    if-nez p0, :cond_0

    return v0

    :cond_0
    const/4 v1, 0x0

    .line 59
    :goto_0
    sget-object v2, Lcom/kashi/imebar/phrase/KashiFn;->VALUES:[Ljava/lang/String;

    array-length v3, v2

    if-ge v1, v3, :cond_2

    aget-object v2, v2, v1

    invoke-virtual {v2, p0}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v2

    if-eqz v2, :cond_1

    return v1

    :cond_1
    add-int/lit8 v1, v1, 0x1

    goto :goto_0

    :cond_2
    return v0
.end method

.method static key(Landroid/view/inputmethod/InputConnection;II)V
    .locals 9

    if-nez p0, :cond_0

    return-void

    .line 507
    :cond_0
    invoke-static {}, Landroid/os/SystemClock;->uptimeMillis()J

    move-result-wide v1

    .line 508
    new-instance v0, Landroid/view/KeyEvent;

    const/4 v5, 0x0

    const/4 v7, 0x0

    move-wide v3, v1

    move v6, p1

    move v8, p2

    invoke-direct/range {v0 .. v8}, Landroid/view/KeyEvent;-><init>(JJIIII)V

    invoke-interface {p0, v0}, Landroid/view/inputmethod/InputConnection;->sendKeyEvent(Landroid/view/KeyEvent;)Z

    .line 509
    new-instance v0, Landroid/view/KeyEvent;

    const/4 v5, 0x1

    invoke-direct/range {v0 .. v8}, Landroid/view/KeyEvent;-><init>(JJIIII)V

    invoke-interface {p0, v0}, Landroid/view/inputmethod/InputConnection;->sendKeyEvent(Landroid/view/KeyEvent;)Z

    return-void
.end method

.method static synthetic lambda$copyOrCut$3(Landroid/inputmethodservice/InputMethodService;Landroid/view/inputmethod/InputConnection;Z)V
    .locals 0

    .line 534
    invoke-static {p0, p1, p2}, Lcom/kashi/imebar/phrase/KashiFn;->wholeField(Landroid/inputmethodservice/InputMethodService;Landroid/view/inputmethod/InputConnection;Z)V

    return-void
.end method

.method static synthetic lambda$fitFunctionList$2(Landroid/content/Context;Ljava/lang/String;ZLjava/lang/Object;Landroid/view/View;)V
    .locals 2

    const/4 p4, 0x3

    .line 310
    new-array p4, p4, [Ljava/lang/Class;

    const/4 v0, 0x0

    const-class v1, Landroid/content/Context;

    aput-object v1, p4, v0

    const/4 v0, 0x1

    const-class v1, Ljava/lang/String;

    aput-object v1, p4, v0

    const/4 v0, 0x2

    sget-object v1, Ljava/lang/Boolean;->TYPE:Ljava/lang/Class;

    aput-object v1, p4, v0

    .line 312
    invoke-static {p2}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;

    move-result-object p2

    filled-new-array {p0, p1, p2}, [Ljava/lang/Object;

    move-result-object p0

    .line 310
    const-string p1, "com.miui.inputmethod.InputMethodUtil"

    const-string p2, "setBottomSelectValue"

    invoke-static {p1, p2, p4, p0}, Lcom/kashi/imebar/phrase/KashiIme;->scall(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Class;[Ljava/lang/Object;)V

    .line 313
    instance-of p0, p3, Landroid/widget/PopupWindow;

    if-eqz p0, :cond_0

    check-cast p3, Landroid/widget/PopupWindow;

    invoke-virtual {p3}, Landroid/widget/PopupWindow;->dismiss()V

    :cond_0
    return-void
.end method

.method static synthetic lambda$setupSlot$0(Ljava/lang/String;Landroid/view/View;)V
    .locals 1

    const/4 v0, 0x1

    .line 152
    invoke-virtual {p1, v0}, Landroid/view/View;->performHapticFeedback(I)Z

    .line 153
    invoke-static {p0}, Lcom/kashi/imebar/phrase/KashiFn;->run(Ljava/lang/String;)V

    return-void
.end method

.method static synthetic lambda$watchDim$1(Landroid/view/View;Z)Z
    .locals 0

    .line 171
    invoke-static {p0, p1}, Lcom/kashi/imebar/phrase/KashiFn;->applyDim(Landroid/view/View;Z)V

    const/4 p0, 0x1

    return p0
.end method

.method static listColor(Landroid/view/View;Z)I
    .locals 6

    .line 371
    invoke-virtual {p0}, Landroid/view/View;->getResources()Landroid/content/res/Resources;

    move-result-object v0

    if-eqz p1, :cond_0

    .line 372
    const-string v1, "input_method_bottom_function_check_state"

    goto :goto_0

    :cond_0
    const-string v1, "input_method_text_color"

    .line 373
    :goto_0
    invoke-virtual {p0}, Landroid/view/View;->getContext()Landroid/content/Context;

    move-result-object v2

    invoke-virtual {v2}, Landroid/content/Context;->getPackageName()Ljava/lang/String;

    move-result-object v2

    const-string v3, "com.miui.phrase"

    filled-new-array {v3, v2}, [Ljava/lang/String;

    move-result-object v2

    const/4 v3, 0x0

    :goto_1
    const/4 v4, 0x2

    if-ge v3, v4, :cond_2

    aget-object v4, v2, v3

    .line 375
    :try_start_0
    const-string v5, "color"

    invoke-virtual {v0, v1, v5, v4}, Landroid/content/res/Resources;->getIdentifier(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)I

    move-result v4

    if-eqz v4, :cond_1

    .line 376
    invoke-virtual {p0}, Landroid/view/View;->getContext()Landroid/content/Context;

    move-result-object v5

    invoke-virtual {v5}, Landroid/content/Context;->getTheme()Landroid/content/res/Resources$Theme;

    move-result-object v5

    invoke-virtual {v0, v4, v5}, Landroid/content/res/Resources;->getColor(ILandroid/content/res/Resources$Theme;)I

    move-result p0
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    return p0

    :catchall_0
    :cond_1
    add-int/lit8 v3, v3, 0x1

    goto :goto_1

    :cond_2
    if-eqz p1, :cond_3

    const p0, -0xf27b01

    return p0

    .line 381
    :cond_3
    invoke-virtual {v0}, Landroid/content/res/Resources;->getConfiguration()Landroid/content/res/Configuration;

    move-result-object p0

    iget p0, p0, Landroid/content/res/Configuration;->uiMode:I

    and-int/lit8 p0, p0, 0x30

    const/16 p1, 0x20

    if-ne p0, p1, :cond_4

    const p0, -0x19000001

    goto :goto_2

    :cond_4
    const/high16 p0, -0x1000000

    :goto_2
    return p0
.end method

.method static resColor(Landroid/view/View;Ljava/lang/String;I)I
    .locals 5

    .line 359
    invoke-virtual {p0}, Landroid/view/View;->getResources()Landroid/content/res/Resources;

    move-result-object v0

    .line 360
    invoke-virtual {p0}, Landroid/view/View;->getContext()Landroid/content/Context;

    move-result-object v1

    invoke-virtual {v1}, Landroid/content/Context;->getPackageName()Ljava/lang/String;

    move-result-object v1

    const-string v2, "com.miui.phrase"

    filled-new-array {v2, v1}, [Ljava/lang/String;

    move-result-object v1

    const/4 v2, 0x0

    :goto_0
    const/4 v3, 0x2

    if-ge v2, v3, :cond_1

    aget-object v3, v1, v2

    .line 362
    :try_start_0
    const-string v4, "color"

    invoke-virtual {v0, p1, v4, v3}, Landroid/content/res/Resources;->getIdentifier(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)I

    move-result v3

    if-eqz v3, :cond_0

    .line 363
    invoke-virtual {p0}, Landroid/view/View;->getContext()Landroid/content/Context;

    move-result-object v4

    invoke-virtual {v4}, Landroid/content/Context;->getTheme()Landroid/content/res/Resources$Theme;

    move-result-object v4

    invoke-virtual {v0, v3, v4}, Landroid/content/res/Resources;->getColor(ILandroid/content/res/Resources$Theme;)I

    move-result p0
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    return p0

    :catchall_0
    :cond_0
    add-int/lit8 v2, v2, 0x1

    goto :goto_0

    :cond_1
    return p2
.end method

.method static run(Ljava/lang/String;)V
    .locals 7

    .line 388
    invoke-static {}, Lcom/kashi/imebar/phrase/KashiFn;->ims()Landroid/inputmethodservice/InputMethodService;

    move-result-object v0

    if-nez v0, :cond_0

    goto/16 :goto_1

    .line 391
    :cond_0
    :try_start_0
    invoke-virtual {v0}, Landroid/inputmethodservice/InputMethodService;->getCurrentInputConnection()Landroid/view/inputmethod/InputConnection;

    move-result-object v1

    .line 392
    invoke-virtual {p0}, Ljava/lang/String;->hashCode()I

    move-result v2

    const/16 v3, 0x36

    const/4 v4, 0x1

    const/4 v5, 0x0

    sparse-switch v2, :sswitch_data_0

    goto/16 :goto_1

    :sswitch_0
    const-string v1, "kashi_copypaste"

    invoke-virtual {p0, v1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v1

    if-eqz v1, :cond_3

    .line 403
    invoke-static {v0}, Lcom/kashi/imebar/phrase/KashiCopyPaste;->tap(Landroid/inputmethodservice/InputMethodService;)V

    return-void

    .line 392
    :sswitch_1
    const-string v1, "kashi_translate"

    invoke-virtual {p0, v1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v1

    if-eqz v1, :cond_3

    .line 397
    const-string v1, "com.google.android.apps.inputmethod.libs.translate.ITranslateUiExtension"

    invoke-static {v0, v1}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->toggleExtension(Landroid/inputmethodservice/InputMethodService;Ljava/lang/String;)Z

    return-void

    .line 392
    :sswitch_2
    const-string v2, "kashi_undo"

    invoke-virtual {p0, v2}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v2

    if-eqz v2, :cond_3

    .line 423
    invoke-static {v0, v5}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->undo(Landroid/inputmethodservice/InputMethodService;Z)Z

    move-result v0

    if-nez v0, :cond_3

    const/16 v0, 0x1000

    invoke-static {v1, v3, v0}, Lcom/kashi/imebar/phrase/KashiFn;->key(Landroid/view/inputmethod/InputConnection;II)V

    return-void

    .line 392
    :sswitch_3
    const-string v2, "kashi_redo"

    invoke-virtual {p0, v2}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v2

    if-eqz v2, :cond_3

    .line 426
    invoke-static {v0, v4}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->undo(Landroid/inputmethodservice/InputMethodService;Z)Z

    move-result v0

    if-nez v0, :cond_3

    const/16 v0, 0x1001

    .line 427
    invoke-static {v1, v3, v0}, Lcom/kashi/imebar/phrase/KashiFn;->key(Landroid/view/inputmethod/InputConnection;II)V

    return-void

    .line 392
    :sswitch_4
    const-string v1, "kashi_hide"

    invoke-virtual {p0, v1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v1

    if-eqz v1, :cond_3

    .line 400
    invoke-virtual {v0, v5}, Landroid/inputmethodservice/InputMethodService;->requestHideSelf(I)V

    return-void

    .line 392
    :sswitch_5
    const-string v2, "kashi_copy"

    invoke-virtual {p0, v2}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v2

    if-eqz v2, :cond_3

    .line 413
    invoke-static {v0, v1, v5}, Lcom/kashi/imebar/phrase/KashiFn;->copyOrCut(Landroid/inputmethodservice/InputMethodService;Landroid/view/inputmethod/InputConnection;Z)V

    return-void

    .line 392
    :sswitch_6
    const-string v0, "kashi_start"

    invoke-virtual {p0, v0}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v0

    if-eqz v0, :cond_3

    if-eqz v1, :cond_3

    .line 431
    invoke-interface {v1, v5, v5}, Landroid/view/inputmethod/InputConnection;->setSelection(II)Z

    return-void

    .line 392
    :sswitch_7
    const-string v2, "kashi_paste"

    invoke-virtual {p0, v2}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v2

    if-eqz v2, :cond_3

    .line 406
    const-class v2, Landroid/content/ClipboardManager;

    invoke-virtual {v0, v2}, Landroid/inputmethodservice/InputMethodService;->getSystemService(Ljava/lang/Class;)Ljava/lang/Object;

    move-result-object v2

    check-cast v2, Landroid/content/ClipboardManager;

    const/4 v3, 0x0

    if-eqz v2, :cond_1

    .line 407
    invoke-virtual {v2}, Landroid/content/ClipboardManager;->getPrimaryClip()Landroid/content/ClipData;

    move-result-object v2

    goto :goto_0

    :cond_1
    move-object v2, v3

    :goto_0
    if-eqz v2, :cond_2

    .line 408
    invoke-virtual {v2}, Landroid/content/ClipData;->getItemCount()I

    move-result v6

    if-lez v6, :cond_2

    invoke-virtual {v2, v5}, Landroid/content/ClipData;->getItemAt(I)Landroid/content/ClipData$Item;

    move-result-object v2

    invoke-virtual {v2, v0}, Landroid/content/ClipData$Item;->coerceToText(Landroid/content/Context;)Ljava/lang/CharSequence;

    move-result-object v3

    :cond_2
    if-eqz v1, :cond_3

    if-eqz v3, :cond_3

    .line 409
    invoke-interface {v3}, Ljava/lang/CharSequence;->length()I

    move-result v0

    if-lez v0, :cond_3

    invoke-interface {v1, v3, v4}, Landroid/view/inputmethod/InputConnection;->commitText(Ljava/lang/CharSequence;I)Z

    return-void

    .line 392
    :sswitch_8
    const-string v1, "kashi_emoji"

    invoke-virtual {p0, v1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v1

    if-eqz v1, :cond_3

    const/16 v1, 0x13d

    .line 394
    invoke-static {v0, v1}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sendImeKey(Landroid/inputmethodservice/InputMethodService;I)Z

    return-void

    .line 392
    :sswitch_9
    const-string v0, "kashi_clear"

    invoke-virtual {p0, v0}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v0

    if-eqz v0, :cond_3

    .line 439
    invoke-static {v1}, Lcom/kashi/imebar/phrase/KashiFn;->clear(Landroid/view/inputmethod/InputConnection;)V

    return-void

    .line 392
    :sswitch_a
    const-string v0, "kashi_end"

    invoke-virtual {p0, v0}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v0

    if-eqz v0, :cond_3

    .line 434
    invoke-static {v1}, Lcom/kashi/imebar/phrase/KashiFn;->fieldLength(Landroid/view/inputmethod/InputConnection;)I

    move-result v0

    if-eqz v1, :cond_3

    if-ltz v0, :cond_3

    .line 435
    invoke-interface {v1, v0, v0}, Landroid/view/inputmethod/InputConnection;->setSelection(II)Z

    return-void

    .line 392
    :sswitch_b
    const-string v2, "kashi_cut"

    invoke-virtual {p0, v2}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v2

    if-eqz v2, :cond_3

    .line 416
    invoke-static {v0, v1, v4}, Lcom/kashi/imebar/phrase/KashiFn;->copyOrCut(Landroid/inputmethodservice/InputMethodService;Landroid/view/inputmethod/InputConnection;Z)V

    return-void

    .line 392
    :sswitch_c
    const-string v0, "kashi_select_all"

    invoke-virtual {p0, v0}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v0

    if-eqz v0, :cond_3

    if-eqz v1, :cond_3

    const v0, 0x102001f

    .line 419
    invoke-interface {v1, v0}, Landroid/view/inputmethod/InputConnection;->performContextMenuAction(I)Z
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    :cond_3
    :goto_1
    return-void

    :catchall_0
    move-exception v0

    .line 445
    new-instance v1, Ljava/lang/StringBuilder;

    const-string v2, "run "

    invoke-direct {v1, v2}, Ljava/lang/StringBuilder;-><init>(Ljava/lang/String;)V

    invoke-virtual {v1, p0}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    invoke-virtual {v1}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object p0

    const-string v1, "KashiPhrase"

    invoke-static {v1, p0, v0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    return-void

    :sswitch_data_0
    .sparse-switch
        -0x49fca0e1 -> :sswitch_c
        -0x303aa5df -> :sswitch_b
        -0x303a9f46 -> :sswitch_a
        -0xc2ced94 -> :sswitch_9
        -0xc10239b -> :sswitch_8
        -0xb7a854e -> :sswitch_7
        -0xb47df7f -> :sswitch_6
        0x28e5d376 -> :sswitch_5
        0x28e80143 -> :sswitch_4
        0x28ec7dff -> :sswitch_3
        0x28edfce5 -> :sswitch_2
        0x609525ed -> :sswitch_1
        0x7c7a04dd -> :sswitch_0
    .end sparse-switch
.end method

.method public static setListIcon(Landroid/widget/ImageView;Landroid/content/res/TypedArray;IZ)V
    .locals 3

    const/4 v0, 0x0

    if-eqz p1, :cond_0

    .line 209
    invoke-virtual {p1}, Landroid/content/res/TypedArray;->length()I

    move-result v1

    goto :goto_0

    :cond_0
    move v1, v0

    :goto_0
    if-ge p2, v1, :cond_1

    .line 211
    invoke-virtual {p1, p2, v0}, Landroid/content/res/TypedArray;->getResourceId(II)I

    move-result p1

    invoke-virtual {p0, p1}, Landroid/widget/ImageView;->setImageResource(I)V

    return-void

    .line 214
    :cond_1
    const-string v0, "com.miui.inputmethod.InputMethodUtil"

    const-string v1, "sBottomValueList"

    invoke-static {v0, v1}, Lcom/kashi/imebar/phrase/KashiIme;->sget(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/Object;

    move-result-object v0

    .line 215
    instance-of v1, v0, Ljava/util/List;

    const/4 v2, 0x0

    if-eqz v1, :cond_2

    check-cast v0, Ljava/util/List;

    invoke-interface {v0}, Ljava/util/List;->size()I

    move-result v1

    if-ge p2, v1, :cond_2

    .line 216
    invoke-interface {v0, p2}, Ljava/util/List;->get(I)Ljava/lang/Object;

    move-result-object p2

    check-cast p2, Ljava/lang/String;

    goto :goto_1

    :cond_2
    move-object p2, v2

    .line 217
    :goto_1
    invoke-static {p2}, Lcom/kashi/imebar/phrase/KashiFn;->index(Ljava/lang/String;)I

    move-result p2

    if-gez p2, :cond_3

    .line 219
    invoke-virtual {p0, v2}, Landroid/widget/ImageView;->setImageDrawable(Landroid/graphics/drawable/Drawable;)V

    return-void

    .line 222
    :cond_3
    new-instance v0, Lcom/kashi/imebar/phrase/KashiLineIcon;

    sget-object v1, Lcom/kashi/imebar/phrase/KashiFn;->ICONS:[I

    aget p2, v1, p2

    invoke-static {p0, p3}, Lcom/kashi/imebar/phrase/KashiFn;->listColor(Landroid/view/View;Z)I

    move-result p3

    invoke-direct {v0, p2, p3}, Lcom/kashi/imebar/phrase/KashiLineIcon;-><init>(II)V

    invoke-static {p0, p1}, Lcom/kashi/imebar/phrase/KashiFn;->stockIconSize(Landroid/view/View;Landroid/content/res/TypedArray;)I

    move-result p1

    invoke-virtual {v0, p1}, Lcom/kashi/imebar/phrase/KashiLineIcon;->size(I)Lcom/kashi/imebar/phrase/KashiLineIcon;

    move-result-object p1

    invoke-virtual {p0, p1}, Landroid/widget/ImageView;->setImageDrawable(Landroid/graphics/drawable/Drawable;)V

    return-void
.end method

.method public static setListIconBlack(Landroid/widget/ImageView;Landroid/content/res/TypedArray;I)V
    .locals 1

    const/4 v0, 0x0

    .line 354
    invoke-static {p0, p1, p2, v0}, Lcom/kashi/imebar/phrase/KashiFn;->setListIcon(Landroid/widget/ImageView;Landroid/content/res/TypedArray;IZ)V

    return-void
.end method

.method public static setListIconBlue(Landroid/widget/ImageView;Landroid/content/res/TypedArray;I)V
    .locals 1

    const/4 v0, 0x1

    .line 350
    invoke-static {p0, p1, p2, v0}, Lcom/kashi/imebar/phrase/KashiFn;->setListIcon(Landroid/widget/ImageView;Landroid/content/res/TypedArray;IZ)V

    return-void
.end method

.method static setupSlot(Ljava/lang/String;Landroid/view/View;Landroid/view/View;Z)V
    .locals 5

    if-eqz p1, :cond_3

    if-nez p2, :cond_0

    goto :goto_1

    .line 139
    :cond_0
    invoke-static {p0}, Lcom/kashi/imebar/phrase/KashiFn;->index(Ljava/lang/String;)I

    move-result v0

    if-eqz p3, :cond_1

    .line 140
    const-string v1, "sCanPopCloudClipboardViewLeft"

    goto :goto_0

    :cond_1
    const-string v1, "sCanPopCloudClipboardViewRight"

    :goto_0
    const/4 v2, 0x0

    invoke-static {v2}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;

    move-result-object v3

    const-string v4, "com.miui.inputmethod.MiuiClipboardManager"

    invoke-static {v4, v1, v3}, Lcom/kashi/imebar/phrase/KashiIme;->sset(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Object;)V

    .line 141
    invoke-virtual {p1, v2}, Landroid/view/View;->setVisibility(I)V

    .line 143
    new-instance v1, Lcom/kashi/imebar/phrase/KashiLineIcon;

    sget-object v2, Lcom/kashi/imebar/phrase/KashiFn;->ICONS:[I

    aget v2, v2, v0

    const v3, -0x8b8b8c

    invoke-direct {v1, v2, v3}, Lcom/kashi/imebar/phrase/KashiLineIcon;-><init>(II)V

    invoke-virtual {p2, v1}, Landroid/view/View;->setBackground(Landroid/graphics/drawable/Drawable;)V

    .line 145
    const-string v1, "com.miui.inputmethod.InputMethodUtil"

    const-string v2, "sIconDrawableIdList"

    invoke-static {v1, v2}, Lcom/kashi/imebar/phrase/KashiIme;->sget(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/Object;

    move-result-object v1

    .line 146
    instance-of v2, v1, Ljava/util/List;

    if-eqz v2, :cond_2

    check-cast v1, Ljava/util/List;

    invoke-interface {v1}, Ljava/util/List;->isEmpty()Z

    move-result v2

    if-nez v2, :cond_2

    .line 148
    invoke-interface {v1}, Ljava/util/List;->size()I

    move-result v2

    add-int/lit8 v2, v2, -0x1

    invoke-interface {v1, v2}, Ljava/util/List;->get(I)Ljava/lang/Object;

    move-result-object v1

    invoke-virtual {p1, v1}, Landroid/view/View;->setTag(Ljava/lang/Object;)V

    .line 150
    :cond_2
    new-instance v1, Lcom/kashi/imebar/phrase/KashiFn$1;

    invoke-direct {v1, p0}, Lcom/kashi/imebar/phrase/KashiFn$1;-><init>(Ljava/lang/String;)V

    invoke-virtual {p1, v1}, Landroid/view/View;->setOnClickListener(Landroid/view/View$OnClickListener;)V

    .line 155
    invoke-virtual {p1}, Landroid/view/View;->getContext()Landroid/content/Context;

    move-result-object p0

    sget-object v1, Lcom/kashi/imebar/phrase/KashiFn;->TITLES:[Ljava/lang/String;

    aget-object v0, v1, v0

    invoke-static {p0, v0}, Lcom/kashi/imebar/phrase/KashiStr;->t(Landroid/content/Context;Ljava/lang/String;)Ljava/lang/String;

    move-result-object p0

    invoke-virtual {p1, p0}, Landroid/view/View;->setContentDescription(Ljava/lang/CharSequence;)V

    .line 156
    invoke-static {p2, p3}, Lcom/kashi/imebar/phrase/KashiFn;->watchDim(Landroid/view/View;Z)V

    :cond_3
    :goto_1
    return-void
.end method

.method static stockIconSize(Landroid/view/View;Landroid/content/res/TypedArray;)I
    .locals 1

    if-eqz p1, :cond_0

    .line 228
    :try_start_0
    invoke-virtual {p1}, Landroid/content/res/TypedArray;->length()I

    move-result v0

    if-lez v0, :cond_0

    const/4 v0, 0x0

    invoke-virtual {p1, v0}, Landroid/content/res/TypedArray;->getDrawable(I)Landroid/graphics/drawable/Drawable;

    move-result-object p1

    goto :goto_0

    :cond_0
    const/4 p1, 0x0

    :goto_0
    if-eqz p1, :cond_1

    .line 229
    invoke-virtual {p1}, Landroid/graphics/drawable/Drawable;->getIntrinsicWidth()I

    move-result v0

    if-lez v0, :cond_1

    invoke-virtual {p1}, Landroid/graphics/drawable/Drawable;->getIntrinsicWidth()I

    move-result p0
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    return p0

    .line 232
    :catchall_0
    :cond_1
    invoke-virtual {p0}, Landroid/view/View;->getResources()Landroid/content/res/Resources;

    move-result-object p0

    invoke-virtual {p0}, Landroid/content/res/Resources;->getDisplayMetrics()Landroid/util/DisplayMetrics;

    move-result-object p0

    iget p0, p0, Landroid/util/DisplayMetrics;->density:F

    const/high16 p1, 0x41c00000    # 24.0f

    mul-float/2addr p0, p1

    invoke-static {p0}, Ljava/lang/Math;->round(F)I

    move-result p0

    return p0
.end method

.method public static thirdPartyLanguage()Z
    .locals 4

    .line 493
    invoke-static {}, Lcom/kashi/imebar/phrase/KashiFn;->ims()Landroid/inputmethodservice/InputMethodService;

    move-result-object v0

    .line 494
    invoke-static {v0}, Lcom/kashi/imebar/phrase/KashiFn;->xiaomiIme(Landroid/inputmethodservice/InputMethodService;)Z

    move-result v1

    if-eqz v1, :cond_0

    const/4 v0, 0x0

    return v0

    :cond_0
    const/4 v1, 0x1

    .line 496
    :try_start_0
    invoke-virtual {v0, v1}, Landroid/inputmethodservice/InputMethodService;->switchToNextInputMethod(Z)Z

    move-result v2

    if-nez v2, :cond_1

    const/16 v2, 0xcc

    .line 497
    invoke-static {v0, v2}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sendImeKey(Landroid/inputmethodservice/InputMethodService;I)Z

    move-result v2

    if-nez v2, :cond_1

    invoke-static {v0}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->switchLanguage(Landroid/inputmethodservice/InputMethodService;)Z
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    goto :goto_0

    :catchall_0
    move-exception v0

    .line 500
    const-string v2, "KashiPhrase"

    const-string v3, "language"

    invoke-static {v2, v3, v0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    :cond_1
    :goto_0
    return v1
.end method

.method public static thirdPartyVoice()Z
    .locals 10

    .line 463
    const-string v0, "voice"

    invoke-static {}, Lcom/kashi/imebar/phrase/KashiFn;->ims()Landroid/inputmethodservice/InputMethodService;

    move-result-object v1

    .line 464
    invoke-static {v1}, Lcom/kashi/imebar/phrase/KashiFn;->xiaomiIme(Landroid/inputmethodservice/InputMethodService;)Z

    move-result v2

    const/4 v3, 0x0

    if-eqz v2, :cond_0

    return v3

    :cond_0
    const/4 v2, 0x1

    .line 466
    :try_start_0
    invoke-static {v1}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->isGboard(Landroid/inputmethodservice/InputMethodService;)Z

    move-result v4

    if-eqz v4, :cond_1

    sget v4, Landroid/os/Build$VERSION;->SDK_INT:I

    const/16 v5, 0x23

    if-lt v4, v5, :cond_1

    const/16 v4, 0x13f

    .line 467
    invoke-static {v1, v4}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sendImeKey(Landroid/inputmethodservice/InputMethodService;I)Z

    move-result v4

    if-eqz v4, :cond_1

    return v2

    .line 468
    :cond_1
    const-class v4, Landroid/view/inputmethod/InputMethodManager;

    invoke-virtual {v1, v4}, Landroid/inputmethodservice/InputMethodService;->getSystemService(Ljava/lang/Class;)Ljava/lang/Object;

    move-result-object v4

    check-cast v4, Landroid/view/inputmethod/InputMethodManager;

    if-eqz v4, :cond_4

    .line 470
    invoke-virtual {v4}, Landroid/view/inputmethod/InputMethodManager;->getEnabledInputMethodList()Ljava/util/List;

    move-result-object v5

    invoke-interface {v5}, Ljava/util/List;->iterator()Ljava/util/Iterator;

    move-result-object v5

    :cond_2
    invoke-interface {v5}, Ljava/util/Iterator;->hasNext()Z

    move-result v6

    if-eqz v6, :cond_4

    invoke-interface {v5}, Ljava/util/Iterator;->next()Ljava/lang/Object;

    move-result-object v6

    check-cast v6, Landroid/view/inputmethod/InputMethodInfo;

    .line 472
    invoke-virtual {v4, v6, v2}, Landroid/view/inputmethod/InputMethodManager;->getEnabledInputMethodSubtypeList(Landroid/view/inputmethod/InputMethodInfo;Z)Ljava/util/List;

    move-result-object v7

    invoke-interface {v7}, Ljava/util/List;->iterator()Ljava/util/Iterator;

    move-result-object v7

    :cond_3
    invoke-interface {v7}, Ljava/util/Iterator;->hasNext()Z

    move-result v8

    if-eqz v8, :cond_2

    invoke-interface {v7}, Ljava/util/Iterator;->next()Ljava/lang/Object;

    move-result-object v8

    check-cast v8, Landroid/view/inputmethod/InputMethodSubtype;

    .line 473
    invoke-virtual {v8}, Landroid/view/inputmethod/InputMethodSubtype;->getMode()Ljava/lang/String;

    move-result-object v9

    invoke-virtual {v0, v9}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v9

    if-eqz v9, :cond_3

    .line 474
    invoke-virtual {v6}, Landroid/view/inputmethod/InputMethodInfo;->getId()Ljava/lang/String;

    move-result-object v3

    invoke-virtual {v1, v3, v8}, Landroid/inputmethodservice/InputMethodService;->switchInputMethod(Ljava/lang/String;Landroid/view/inputmethod/InputMethodSubtype;)V

    return v2

    .line 480
    :cond_4
    const-string v4, "No voice typing for this keyboard"

    invoke-static {v1, v4}, Lcom/kashi/imebar/phrase/KashiStr;->t(Landroid/content/Context;Ljava/lang/String;)Ljava/lang/String;

    move-result-object v4

    invoke-static {v1, v4, v3}, Landroid/widget/Toast;->makeText(Landroid/content/Context;Ljava/lang/CharSequence;I)Landroid/widget/Toast;

    move-result-object v1

    invoke-virtual {v1}, Landroid/widget/Toast;->show()V
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    goto :goto_0

    :catchall_0
    move-exception v1

    .line 482
    const-string v3, "KashiPhrase"

    invoke-static {v3, v0, v1}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    :goto_0
    return v2
.end method

.method static usableNow(Ljava/lang/String;)Z
    .locals 3

    .line 196
    const-string v0, "kashi_undo"

    invoke-virtual {v0, p0}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v0

    const-string v1, "kashi_redo"

    const/4 v2, 0x1

    if-nez v0, :cond_0

    invoke-virtual {v1, p0}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v0

    if-nez v0, :cond_0

    return v2

    .line 197
    :cond_0
    invoke-static {}, Lcom/kashi/imebar/phrase/KashiFn;->ims()Landroid/inputmethodservice/InputMethodService;

    move-result-object v0

    if-nez v0, :cond_1

    return v2

    .line 199
    :cond_1
    invoke-virtual {v1, p0}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result p0

    invoke-static {v0, p0}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->undoState(Landroid/inputmethodservice/InputMethodService;Z)I

    move-result p0

    const/4 v1, 0x0

    if-ltz p0, :cond_3

    if-ne p0, v2, :cond_2

    return v2

    :cond_2
    return v1

    .line 201
    :cond_3
    invoke-virtual {v0}, Landroid/inputmethodservice/InputMethodService;->getCurrentInputEditorInfo()Landroid/view/inputmethod/EditorInfo;

    move-result-object p0

    .line 202
    invoke-virtual {v0}, Landroid/inputmethodservice/InputMethodService;->getCurrentInputConnection()Landroid/view/inputmethod/InputConnection;

    move-result-object v0

    if-eqz v0, :cond_4

    if-eqz p0, :cond_4

    iget p0, p0, Landroid/view/inputmethod/EditorInfo;->inputType:I

    if-eqz p0, :cond_4

    return v2

    :cond_4
    return v1
.end method

.method static watchDim(Landroid/view/View;Z)V
    .locals 2

    .line 166
    sget-object v0, Lcom/kashi/imebar/phrase/KashiFn;->sWatched:Ljava/util/Set;

    invoke-interface {v0, p0}, Ljava/util/Set;->add(Ljava/lang/Object;)Z

    move-result v0

    if-nez v0, :cond_0

    .line 167
    invoke-static {p0, p1}, Lcom/kashi/imebar/phrase/KashiFn;->applyDim(Landroid/view/View;Z)V

    return-void

    .line 170
    :cond_0
    invoke-virtual {p0}, Landroid/view/View;->getViewTreeObserver()Landroid/view/ViewTreeObserver;

    move-result-object v0

    new-instance v1, Lcom/kashi/imebar/phrase/KashiFn$2;

    invoke-direct {v1, p0, p1}, Lcom/kashi/imebar/phrase/KashiFn$2;-><init>(Landroid/view/View;Z)V

    invoke-virtual {v0, v1}, Landroid/view/ViewTreeObserver;->addOnPreDrawListener(Landroid/view/ViewTreeObserver$OnPreDrawListener;)V

    .line 174
    invoke-static {p0, p1}, Lcom/kashi/imebar/phrase/KashiFn;->applyDim(Landroid/view/View;Z)V

    return-void
.end method

.method static wholeField(Landroid/inputmethodservice/InputMethodService;Landroid/view/inputmethod/InputConnection;Z)V
    .locals 4

    .line 538
    new-instance v0, Landroid/view/inputmethod/ExtractedTextRequest;

    invoke-direct {v0}, Landroid/view/inputmethod/ExtractedTextRequest;-><init>()V

    const/4 v1, 0x0

    invoke-interface {p1, v0, v1}, Landroid/view/inputmethod/InputConnection;->getExtractedText(Landroid/view/inputmethod/ExtractedTextRequest;I)Landroid/view/inputmethod/ExtractedText;

    move-result-object v0

    if-eqz v0, :cond_4

    .line 539
    iget-object v2, v0, Landroid/view/inputmethod/ExtractedText;->text:Ljava/lang/CharSequence;

    if-eqz v2, :cond_4

    iget-object v2, v0, Landroid/view/inputmethod/ExtractedText;->text:Ljava/lang/CharSequence;

    invoke-interface {v2}, Ljava/lang/CharSequence;->length()I

    move-result v2

    if-nez v2, :cond_0

    goto :goto_1

    .line 540
    :cond_0
    const-class v2, Landroid/content/ClipboardManager;

    invoke-virtual {p0, v2}, Landroid/inputmethodservice/InputMethodService;->getSystemService(Ljava/lang/Class;)Ljava/lang/Object;

    move-result-object v2

    check-cast v2, Landroid/content/ClipboardManager;

    if-eqz v2, :cond_1

    .line 541
    const-string v3, "text"

    iget-object v0, v0, Landroid/view/inputmethod/ExtractedText;->text:Ljava/lang/CharSequence;

    invoke-static {v3, v0}, Landroid/content/ClipData;->newPlainText(Ljava/lang/CharSequence;Ljava/lang/CharSequence;)Landroid/content/ClipData;

    move-result-object v0

    invoke-virtual {v2, v0}, Landroid/content/ClipboardManager;->setPrimaryClip(Landroid/content/ClipData;)V

    :cond_1
    if-eqz p2, :cond_2

    .line 542
    invoke-static {p1}, Lcom/kashi/imebar/phrase/KashiFn;->clear(Landroid/view/inputmethod/InputConnection;)V

    :cond_2
    if-eqz p2, :cond_3

    .line 543
    const-string p1, "Cut all text"

    goto :goto_0

    :cond_3
    const-string p1, "Copied all text"

    :goto_0
    invoke-static {p0, p1}, Lcom/kashi/imebar/phrase/KashiStr;->t(Landroid/content/Context;Ljava/lang/String;)Ljava/lang/String;

    move-result-object p1

    invoke-static {p0, p1, v1}, Landroid/widget/Toast;->makeText(Landroid/content/Context;Ljava/lang/CharSequence;I)Landroid/widget/Toast;

    move-result-object p0

    invoke-virtual {p0}, Landroid/widget/Toast;->show()V

    :cond_4
    :goto_1
    return-void
.end method

.method static xiaomiIme(Landroid/inputmethodservice/InputMethodService;)Z
    .locals 1

    if-eqz p0, :cond_1

    .line 453
    sget-object v0, Lcom/kashi/imebar/phrase/KashiIme;->XIAOMI_IMES:Ljava/util/List;

    invoke-virtual {p0}, Landroid/inputmethodservice/InputMethodService;->getPackageName()Ljava/lang/String;

    move-result-object p0

    invoke-interface {v0, p0}, Ljava/util/List;->contains(Ljava/lang/Object;)Z

    move-result p0

    if-eqz p0, :cond_0

    goto :goto_0

    :cond_0
    const/4 p0, 0x0

    return p0

    :cond_1
    :goto_0
    const/4 p0, 0x1

    return p0
.end method
