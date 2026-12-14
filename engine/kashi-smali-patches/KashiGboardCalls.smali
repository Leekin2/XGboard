.class final Lcom/kashi/imebar/phrase/KashiGboardCalls;
.super Ljava/lang/Object;
.source "KashiGboardCalls.java"


# static fields
.field private static final CLOSE_EXTENSION:I = -0x274c

.field static final GBOARD:Ljava/lang/String; = "com.google.android.inputmethod.latin"

.field static final GBOARD_REDO:I = -0x27a3

.field static final GBOARD_UNDO:I = -0x273d

.field static final KEYCODE_DICTATE:I = 0x13f

.field static final KEYCODE_EMOJI_PICKER:I = 0x13d

.field private static final MM:Ljava/lang/String; = "com.google.android.libraries.inputmethod.module.ModuleManager"

.field private static final MODULE_MANAGER:Ljava/lang/String; = "com.google.android.libraries.inputmethod.module.ModuleManager"

.field private static final OPEN_EXTENSION:I = -0x274a

.field static final TAG:Ljava/lang/String; = "KashiPhrase"

.field static final TRANSLATE:Ljava/lang/String; = "com.google.android.apps.inputmethod.libs.translate.ITranslateUiExtension"

.field private static sFactory:Ljava/lang/reflect/Method;

.field private static sFor:Ljava/lang/ClassLoader;

.field private static sKeyData:Ljava/lang/reflect/Constructor;
    .annotation system Ldalvik/annotation/Signature;
        value = {
            "Ljava/lang/reflect/Constructor<",
            "*>;"
        }
    .end annotation
.end field

.field private static sManager:Ljava/lang/Object;

.field private static sSearched:Z

.field private static sSink:Ljava/lang/reflect/Method;

.field private static final sSlots:Ljava/util/List;
    .annotation system Ldalvik/annotation/Signature;
        value = {
            "Ljava/util/List<",
            "Ljava/lang/reflect/Field;",
            ">;"
        }
    .end annotation
.end field

.field private static final sStale:Ljava/util/Set;
    .annotation system Ldalvik/annotation/Signature;
        value = {
            "Ljava/util/Set<",
            "Ljava/lang/reflect/Field;",
            ">;"
        }
    .end annotation
.end field

.field private static sUndoFor:Ljava/lang/ClassLoader;

.field private static sUndoIdx:Ljava/lang/reflect/Field;

.field private static sUndoImpl:Ljava/lang/Class;
    .annotation system Ldalvik/annotation/Signature;
        value = {
            "Ljava/lang/Class<",
            "*>;"
        }
    .end annotation
.end field

.field private static sUndoInfo:Ljava/lang/Object;

.field private static sUndoList:Ljava/lang/reflect/Field;

.field private static sUndoObj:Ljava/lang/reflect/Method;

.field private static sUndoRetry:J

.field private static sUndoStackF:Ljava/lang/reflect/Field;

.field private static sUndoTask:Ljava/lang/reflect/Field;

.field private static sWrapperClass:Ljava/lang/reflect/Field;


# direct methods
.method static constructor <clinit>()V
    .locals 1

    .line 269
    new-instance v0, Ljava/util/ArrayList;

    invoke-direct {v0}, Ljava/util/ArrayList;-><init>()V

    sput-object v0, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sSlots:Ljava/util/List;

    .line 270
    new-instance v0, Ljava/util/HashSet;

    invoke-direct {v0}, Ljava/util/HashSet;-><init>()V

    sput-object v0, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sStale:Ljava/util/Set;

    return-void
.end method

.method private constructor <init>()V
    .locals 0

    .line 43
    invoke-direct {p0}, Ljava/lang/Object;-><init>()V

    return-void
.end method

.method static canOpenExtension(Landroid/inputmethodservice/InputMethodService;Ljava/lang/String;)Z
    .locals 1

    .line 69
    invoke-static {p0}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->isGboard(Landroid/inputmethodservice/InputMethodService;)Z

    move-result v0

    if-eqz v0, :cond_0

    invoke-static {p0, p1}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->extension(Landroid/inputmethodservice/InputMethodService;Ljava/lang/String;)Ljava/lang/Class;

    move-result-object p1

    if-eqz p1, :cond_0

    invoke-static {p0}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->find(Landroid/inputmethodservice/InputMethodService;)Z

    move-result p0

    if-eqz p0, :cond_0

    const/4 p0, 0x1

    return p0

    :cond_0
    const/4 p0, 0x0

    return p0
.end method

.method private static classField(Ljava/lang/Class;)Ljava/lang/reflect/Field;
    .locals 7
    .annotation system Ldalvik/annotation/Signature;
        value = {
            "(",
            "Ljava/lang/Class<",
            "*>;)",
            "Ljava/lang/reflect/Field;"
        }
    .end annotation

    .line 332
    invoke-virtual {p0}, Ljava/lang/Class;->getDeclaredFields()[Ljava/lang/reflect/Field;

    move-result-object p0

    array-length v0, p0

    const/4 v1, 0x0

    const/4 v2, 0x0

    move-object v3, v1

    :goto_0
    if-ge v2, v0, :cond_2

    aget-object v4, p0, v2

    .line 333
    invoke-virtual {v4}, Ljava/lang/reflect/Field;->getType()Ljava/lang/Class;

    move-result-object v5

    const-class v6, Ljava/lang/Class;

    if-ne v5, v6, :cond_1

    invoke-virtual {v4}, Ljava/lang/reflect/Field;->getModifiers()I

    move-result v5

    invoke-static {v5}, Ljava/lang/reflect/Modifier;->isStatic(I)Z

    move-result v5

    if-nez v5, :cond_1

    if-eqz v3, :cond_0

    return-object v1

    :cond_0
    move-object v3, v4

    :cond_1
    add-int/lit8 v2, v2, 0x1

    goto :goto_0

    :cond_2
    return-object v3
.end method

.method private static extension(Landroid/inputmethodservice/InputMethodService;Ljava/lang/String;)Ljava/lang/Class;
    .locals 1
    .annotation system Ldalvik/annotation/Signature;
        value = {
            "(",
            "Landroid/inputmethodservice/InputMethodService;",
            "Ljava/lang/String;",
            ")",
            "Ljava/lang/Class<",
            "*>;"
        }
    .end annotation

    .line 343
    :try_start_0
    invoke-virtual {p0}, Ljava/lang/Object;->getClass()Ljava/lang/Class;

    move-result-object p0

    invoke-virtual {p0}, Ljava/lang/Class;->getClassLoader()Ljava/lang/ClassLoader;

    move-result-object p0

    const/4 v0, 0x0

    invoke-static {p1, v0, p0}, Ljava/lang/Class;->forName(Ljava/lang/String;ZLjava/lang/ClassLoader;)Ljava/lang/Class;

    move-result-object p0
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    return-object p0

    :catchall_0
    const/4 p0, 0x0

    return-object p0
.end method

.method private static declared-synchronized find(Landroid/inputmethodservice/InputMethodService;)Z
    .locals 11

    const-class v0, Lcom/kashi/imebar/phrase/KashiGboardCalls;

    monitor-enter v0

    .line 350
    :try_start_0
    invoke-virtual {p0}, Ljava/lang/Object;->getClass()Ljava/lang/Class;

    move-result-object v1

    invoke-virtual {v1}, Ljava/lang/Class;->getClassLoader()Ljava/lang/ClassLoader;

    move-result-object v1

    .line 351
    sget-object v2, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sFor:Ljava/lang/ClassLoader;

    const/4 v3, 0x0

    if-eq v2, v1, :cond_0

    .line 352
    sput-object v1, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sFor:Ljava/lang/ClassLoader;

    .line 353
    sput-boolean v3, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sSearched:Z

    const/4 v1, 0x0

    .line 354
    sput-object v1, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sFactory:Ljava/lang/reflect/Method;

    sput-object v1, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sSink:Ljava/lang/reflect/Method;

    .line 355
    sput-object v1, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sKeyData:Ljava/lang/reflect/Constructor;

    .line 356
    sput-object v1, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sManager:Ljava/lang/Object;

    .line 357
    sput-object v1, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sWrapperClass:Ljava/lang/reflect/Field;

    .line 358
    sget-object v1, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sSlots:Ljava/util/List;

    invoke-interface {v1}, Ljava/util/List;->clear()V

    .line 359
    sget-object v1, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sStale:Ljava/util/Set;

    invoke-interface {v1}, Ljava/util/Set;->clear()V

    .line 361
    :cond_0
    sget-boolean v1, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sSearched:Z

    const/4 v2, 0x1

    if-eqz v1, :cond_2

    sget-object p0, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sSink:Ljava/lang/reflect/Method;
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_1

    if-eqz p0, :cond_1

    move v3, v2

    :cond_1
    monitor-exit v0

    return v3

    .line 362
    :cond_2
    :try_start_1
    sput-boolean v2, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sSearched:Z
    :try_end_1
    .catchall {:try_start_1 .. :try_end_1} :catchall_1

    .line 364
    :try_start_2
    invoke-virtual {p0}, Ljava/lang/Object;->getClass()Ljava/lang/Class;

    move-result-object v1

    :goto_0
    if-eqz v1, :cond_7

    const-class v4, Landroid/inputmethodservice/InputMethodService;

    if-eq v1, v4, :cond_7

    .line 366
    invoke-virtual {v1}, Ljava/lang/Class;->getDeclaredMethods()[Ljava/lang/reflect/Method;

    move-result-object v4

    array-length v5, v4

    move v6, v3

    :goto_1
    if-ge v6, v5, :cond_6

    aget-object v7, v4, v6

    .line 367
    invoke-virtual {v7}, Ljava/lang/reflect/Method;->getReturnType()Ljava/lang/Class;

    move-result-object v8

    sget-object v9, Ljava/lang/Void;->TYPE:Ljava/lang/Class;

    if-ne v8, v9, :cond_5

    invoke-virtual {v7}, Ljava/lang/reflect/Method;->getModifiers()I

    move-result v8

    invoke-static {v8}, Ljava/lang/reflect/Modifier;->isPublic(I)Z

    move-result v8

    if-eqz v8, :cond_5

    .line 368
    invoke-virtual {v7}, Ljava/lang/reflect/Method;->getModifiers()I

    move-result v8

    invoke-static {v8}, Ljava/lang/reflect/Modifier;->isStatic(I)Z

    move-result v8

    if-eqz v8, :cond_3

    goto/16 :goto_2

    .line 369
    :cond_3
    invoke-virtual {v7}, Ljava/lang/reflect/Method;->getParameterTypes()[Ljava/lang/Class;

    move-result-object v8

    .line 370
    array-length v9, v8

    if-ne v9, v2, :cond_5

    aget-object v9, v8, v3

    invoke-virtual {v9}, Ljava/lang/Class;->isPrimitive()Z

    move-result v9

    if-nez v9, :cond_5

    aget-object v9, v8, v3

    invoke-virtual {v9}, Ljava/lang/Class;->isInterface()Z

    move-result v9

    if-nez v9, :cond_5

    aget-object v9, v8, v3

    .line 371
    invoke-virtual {v9}, Ljava/lang/Class;->getName()Ljava/lang/String;

    move-result-object v9

    const-string v10, "android."

    invoke-virtual {v9, v10}, Ljava/lang/String;->startsWith(Ljava/lang/String;)Z

    move-result v9

    if-nez v9, :cond_5

    aget-object v9, v8, v3

    .line 372
    invoke-virtual {v9}, Ljava/lang/Class;->getName()Ljava/lang/String;

    move-result-object v9

    const-string v10, "java."

    invoke-virtual {v9, v10}, Ljava/lang/String;->startsWith(Ljava/lang/String;)Z

    move-result v9

    if-eqz v9, :cond_4

    goto :goto_2

    .line 373
    :cond_4
    aget-object v8, v8, v3

    invoke-static {v8}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->match(Ljava/lang/Class;)Z

    move-result v8

    if-eqz v8, :cond_5

    .line 374
    sput-object v7, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sSink:Ljava/lang/reflect/Method;

    .line 375
    invoke-virtual {v7, v2}, Ljava/lang/reflect/Method;->setAccessible(Z)V

    .line 376
    const-string v4, "KashiPhrase"

    invoke-virtual {v1}, Ljava/lang/Class;->getName()Ljava/lang/String;

    move-result-object v1

    invoke-virtual {v7}, Ljava/lang/reflect/Method;->getName()Ljava/lang/String;

    move-result-object v5

    sget-object v6, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sFactory:Ljava/lang/reflect/Method;

    invoke-static {v6}, Ljava/lang/String;->valueOf(Ljava/lang/Object;)Ljava/lang/String;

    move-result-object v6

    sget-object v7, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sKeyData:Ljava/lang/reflect/Constructor;

    invoke-static {v7}, Ljava/lang/String;->valueOf(Ljava/lang/Object;)Ljava/lang/String;

    move-result-object v7

    new-instance v8, Ljava/lang/StringBuilder;

    invoke-direct {v8}, Ljava/lang/StringBuilder;-><init>()V

    const-string v9, "gboard events: "

    invoke-virtual {v8, v9}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    invoke-virtual {v8, v1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    const-string v1, "."

    invoke-virtual {v8, v1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    invoke-virtual {v8, v5}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    const-string v1, " / "

    invoke-virtual {v8, v1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    invoke-virtual {v8, v6}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    const-string v1, " / "

    invoke-virtual {v8, v1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    invoke-virtual {v8, v7}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    invoke-virtual {v8}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object v1

    invoke-static {v4, v1}, Landroid/util/Log;->i(Ljava/lang/String;Ljava/lang/String;)I
    :try_end_2
    .catchall {:try_start_2 .. :try_end_2} :catchall_0

    .line 378
    monitor-exit v0

    return v2

    :cond_5
    :goto_2
    add-int/lit8 v6, v6, 0x1

    goto/16 :goto_1

    .line 365
    :cond_6
    :try_start_3
    invoke-virtual {v1}, Ljava/lang/Class;->getSuperclass()Ljava/lang/Class;

    move-result-object v1
    :try_end_3
    .catchall {:try_start_3 .. :try_end_3} :catchall_0

    goto/16 :goto_0

    :catchall_0
    move-exception v1

    .line 383
    :try_start_4
    const-string v2, "KashiPhrase"

    const-string v4, "gboard events"

    invoke-static {v2, v4, v1}, Landroid/util/Log;->w(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    .line 385
    :cond_7
    const-string v1, "KashiPhrase"

    invoke-virtual {p0}, Landroid/inputmethodservice/InputMethodService;->getPackageName()Ljava/lang/String;

    move-result-object p0

    new-instance v2, Ljava/lang/StringBuilder;

    invoke-direct {v2}, Ljava/lang/StringBuilder;-><init>()V

    const-string v4, "gboard event path not found in "

    invoke-virtual {v2, v4}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    invoke-virtual {v2, p0}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    invoke-virtual {v2}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object p0

    invoke-static {v1, p0}, Landroid/util/Log;->i(Ljava/lang/String;Ljava/lang/String;)I
    :try_end_4
    .catchall {:try_start_4 .. :try_end_4} :catchall_1

    .line 386
    monitor-exit v0

    return v3

    :catchall_1
    move-exception p0

    :try_start_5
    monitor-exit v0
    :try_end_5
    .catchall {:try_start_5 .. :try_end_5} :catchall_1

    throw p0
.end method

.method private static findManager(Landroid/inputmethodservice/InputMethodService;)Z
    .locals 15
    .annotation system Ldalvik/annotation/Throws;
        value = {
            Ljava/lang/Exception;
        }
    .end annotation

    .line 289
    sget-object v0, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sManager:Ljava/lang/Object;

    const/4 v1, 0x1

    if-eqz v0, :cond_0

    return v1

    .line 290
    :cond_0
    invoke-virtual {p0}, Ljava/lang/Object;->getClass()Ljava/lang/Class;

    move-result-object v0

    :goto_0
    const/4 v2, 0x0

    if-eqz v0, :cond_a

    const-class v3, Landroid/inputmethodservice/InputMethodService;

    if-eq v0, v3, :cond_a

    .line 292
    invoke-virtual {v0}, Ljava/lang/Class;->getDeclaredFields()[Ljava/lang/reflect/Field;

    move-result-object v3

    array-length v4, v3

    move v5, v2

    :goto_1
    if-ge v5, v4, :cond_9

    aget-object v6, v3, v5

    .line 293
    invoke-virtual {v6}, Ljava/lang/reflect/Field;->getType()Ljava/lang/Class;

    move-result-object v7

    invoke-virtual {v7}, Ljava/lang/Class;->isPrimitive()Z

    move-result v7

    if-nez v7, :cond_8

    invoke-virtual {v6}, Ljava/lang/reflect/Field;->getModifiers()I

    move-result v7

    invoke-static {v7}, Ljava/lang/reflect/Modifier;->isStatic(I)Z

    move-result v7

    if-eqz v7, :cond_1

    goto/16 :goto_6

    .line 294
    :cond_1
    invoke-virtual {v6, v1}, Ljava/lang/reflect/Field;->setAccessible(Z)V

    .line 295
    invoke-virtual {v6, p0}, Ljava/lang/reflect/Field;->get(Ljava/lang/Object;)Ljava/lang/Object;

    move-result-object v6

    if-eqz v6, :cond_8

    .line 296
    invoke-virtual {v6}, Ljava/lang/Object;->getClass()Ljava/lang/Class;

    move-result-object v7

    const-string v8, "com.google.android.libraries.inputmethod.module.ModuleManager"

    invoke-static {v7, v8}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->hasFieldOf(Ljava/lang/Class;Ljava/lang/String;)Z

    move-result v7

    if-nez v7, :cond_2

    goto/16 :goto_6

    .line 297
    :cond_2
    new-instance v7, Ljava/util/HashMap;

    invoke-direct {v7}, Ljava/util/HashMap;-><init>()V

    .line 299
    invoke-virtual {v6}, Ljava/lang/Object;->getClass()Ljava/lang/Class;

    move-result-object v9

    invoke-virtual {v9}, Ljava/lang/Class;->getDeclaredFields()[Ljava/lang/reflect/Field;

    move-result-object v9

    array-length v10, v9

    move v11, v2

    :goto_2
    if-ge v11, v10, :cond_5

    aget-object v12, v9, v11

    .line 300
    invoke-virtual {v12}, Ljava/lang/reflect/Field;->getType()Ljava/lang/Class;

    move-result-object v13

    .line 301
    invoke-virtual {v12}, Ljava/lang/reflect/Field;->getModifiers()I

    move-result v14

    invoke-static {v14}, Ljava/lang/reflect/Modifier;->isStatic(I)Z

    move-result v14

    if-nez v14, :cond_4

    invoke-virtual {v13}, Ljava/lang/Class;->isPrimitive()Z

    move-result v14

    if-nez v14, :cond_4

    .line 302
    invoke-static {v13, v8}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->hasFieldOf(Ljava/lang/Class;Ljava/lang/String;)Z

    move-result v14

    if-eqz v14, :cond_4

    invoke-static {v13}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->classField(Ljava/lang/Class;)Ljava/lang/reflect/Field;

    move-result-object v14

    if-nez v14, :cond_3

    goto :goto_3

    .line 303
    :cond_3
    new-instance v14, Lcom/kashi/imebar/phrase/KashiGboardCalls$0;

    invoke-direct {v14}, Lcom/kashi/imebar/phrase/KashiGboardCalls$0;-><init>()V

    invoke-interface {v7, v13, v14}, Ljava/util/Map;->computeIfAbsent(Ljava/lang/Object;Ljava/util/function/Function;)Ljava/lang/Object;

    move-result-object v13

    check-cast v13, Ljava/util/List;

    invoke-interface {v13, v12}, Ljava/util/List;->add(Ljava/lang/Object;)Z

    :cond_4
    :goto_3
    add-int/lit8 v11, v11, 0x1

    goto :goto_2

    .line 306
    :cond_5
    invoke-interface {v7}, Ljava/util/Map;->entrySet()Ljava/util/Set;

    move-result-object v7

    invoke-interface {v7}, Ljava/util/Set;->iterator()Ljava/util/Iterator;

    move-result-object v7

    :goto_4
    invoke-interface {v7}, Ljava/util/Iterator;->hasNext()Z

    move-result v8

    if-eqz v8, :cond_8

    invoke-interface {v7}, Ljava/util/Iterator;->next()Ljava/lang/Object;

    move-result-object v8

    check-cast v8, Ljava/util/Map$Entry;

    .line 307
    invoke-interface {v8}, Ljava/util/Map$Entry;->getValue()Ljava/lang/Object;

    move-result-object v9

    check-cast v9, Ljava/util/List;

    invoke-interface {v9}, Ljava/util/List;->size()I

    move-result v9

    const/4 v10, 0x2

    if-ge v9, v10, :cond_6

    goto :goto_4

    .line 308
    :cond_6
    sput-object v6, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sManager:Ljava/lang/Object;

    .line 309
    invoke-interface {v8}, Ljava/util/Map$Entry;->getKey()Ljava/lang/Object;

    move-result-object p0

    check-cast p0, Ljava/lang/Class;

    invoke-static {p0}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->classField(Ljava/lang/Class;)Ljava/lang/reflect/Field;

    move-result-object p0

    sput-object p0, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sWrapperClass:Ljava/lang/reflect/Field;

    .line 310
    invoke-virtual {p0, v1}, Ljava/lang/reflect/Field;->setAccessible(Z)V

    .line 311
    invoke-interface {v8}, Ljava/util/Map$Entry;->getValue()Ljava/lang/Object;

    move-result-object p0

    check-cast p0, Ljava/util/List;

    invoke-interface {p0}, Ljava/util/List;->iterator()Ljava/util/Iterator;

    move-result-object p0

    :goto_5
    invoke-interface {p0}, Ljava/util/Iterator;->hasNext()Z

    move-result v0

    if-eqz v0, :cond_7

    invoke-interface {p0}, Ljava/util/Iterator;->next()Ljava/lang/Object;

    move-result-object v0

    check-cast v0, Ljava/lang/reflect/Field;

    .line 312
    invoke-virtual {v0, v1}, Ljava/lang/reflect/Field;->setAccessible(Z)V

    .line 313
    sget-object v2, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sSlots:Ljava/util/List;

    invoke-interface {v2, v0}, Ljava/util/List;->add(Ljava/lang/Object;)Z

    goto :goto_5

    :cond_7
    return v1

    :cond_8
    :goto_6
    add-int/lit8 v5, v5, 0x1

    goto/16 :goto_1

    .line 291
    :cond_9
    invoke-virtual {v0}, Ljava/lang/Class;->getSuperclass()Ljava/lang/Class;

    move-result-object v0

    goto/16 :goto_0

    :cond_a
    return v2
.end method

.method private static findUndo(Landroid/inputmethodservice/InputMethodService;Ljava/lang/ClassLoader;)Z
    .locals 18
    .annotation system Ldalvik/annotation/Throws;
        value = {
            Ljava/lang/Exception;
        }
    .end annotation

    move-object/from16 v0, p1

    .line 163
    const-string v1, "com.google.android.libraries.inputmethod.module.ModuleManager"

    const/4 v2, 0x0

    invoke-static {v1, v2, v0}, Ljava/lang/Class;->forName(Ljava/lang/String;ZLjava/lang/ClassLoader;)Ljava/lang/Class;

    move-result-object v1

    .line 164
    const-string v3, "com.google.android.libraries.inputmethod.module.ModuleManager$ModuleInfo"

    invoke-static {v3, v2, v0}, Ljava/lang/Class;->forName(Ljava/lang/String;ZLjava/lang/ClassLoader;)Ljava/lang/Class;

    move-result-object v3

    const/4 v4, 0x1

    .line 165
    new-array v5, v4, [Ljava/lang/Class;

    const-class v6, Landroid/content/Context;

    aput-object v6, v5, v2

    const-string v6, "getInstance"

    invoke-virtual {v1, v6, v5}, Ljava/lang/Class;->getMethod(Ljava/lang/String;[Ljava/lang/Class;)Ljava/lang/reflect/Method;

    move-result-object v5

    filled-new-array/range {p0 .. p0}, [Ljava/lang/Object;

    move-result-object v6

    const/4 v7, 0x0

    invoke-virtual {v5, v7, v6}, Ljava/lang/reflect/Method;->invoke(Ljava/lang/Object;[Ljava/lang/Object;)Ljava/lang/Object;

    move-result-object v5

    if-nez v5, :cond_0

    return v2

    .line 167
    :cond_0
    const-string v6, "moduleDef"

    invoke-virtual {v3, v6}, Ljava/lang/Class;->getDeclaredField(Ljava/lang/String;)Ljava/lang/reflect/Field;

    move-result-object v6

    .line 168
    const-string v8, "createModuleFutureTask"

    invoke-virtual {v3, v8}, Ljava/lang/Class;->getDeclaredField(Ljava/lang/String;)Ljava/lang/reflect/Field;

    move-result-object v8

    .line 169
    new-array v9, v2, [Ljava/lang/Class;

    const-string v9, "getModuleObject"

    invoke-virtual {v3, v9, v7}, Ljava/lang/Class;->getDeclaredMethod(Ljava/lang/String;[Ljava/lang/Class;)Ljava/lang/reflect/Method;

    move-result-object v9

    .line 170
    invoke-virtual {v6, v4}, Ljava/lang/reflect/Field;->setAccessible(Z)V

    .line 171
    invoke-virtual {v8, v4}, Ljava/lang/reflect/Field;->setAccessible(Z)V

    .line 172
    invoke-virtual {v9, v4}, Ljava/lang/reflect/Method;->setAccessible(Z)V

    .line 176
    :try_start_0
    const-string v6, "com.google.android.libraries.inputmethod.module.ModuleManager$ModuleInitListener"

    invoke-static {v6, v2, v0}, Ljava/lang/Class;->forName(Ljava/lang/String;ZLjava/lang/ClassLoader;)Ljava/lang/Class;

    move-result-object v0

    const-string v6, "moduleInfo"

    invoke-virtual {v0, v6}, Ljava/lang/Class;->getDeclaredField(Ljava/lang/String;)Ljava/lang/reflect/Field;

    move-result-object v0
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    .line 177
    :try_start_1
    invoke-virtual {v0, v4}, Ljava/lang/reflect/Field;->setAccessible(Z)V
    :try_end_1
    .catchall {:try_start_1 .. :try_end_1} :catchall_1

    goto :goto_0

    :catchall_0
    move-object v0, v7

    .line 180
    :catchall_1
    :goto_0
    invoke-virtual {v1}, Ljava/lang/Class;->getDeclaredFields()[Ljava/lang/reflect/Field;

    move-result-object v1

    array-length v6, v1

    move v10, v2

    :goto_1
    if-ge v10, v6, :cond_c

    aget-object v11, v1, v10

    .line 181
    invoke-virtual {v11}, Ljava/lang/reflect/Field;->getModifiers()I

    move-result v12

    invoke-static {v12}, Ljava/lang/reflect/Modifier;->isStatic(I)Z

    move-result v12

    if-eqz v12, :cond_2

    :cond_1
    :goto_2
    move/from16 v16, v2

    goto/16 :goto_6

    .line 182
    :cond_2
    invoke-virtual {v11, v4}, Ljava/lang/reflect/Field;->setAccessible(Z)V

    .line 183
    invoke-virtual {v11, v5}, Ljava/lang/reflect/Field;->get(Ljava/lang/Object;)Ljava/lang/Object;

    move-result-object v11

    .line 184
    instance-of v12, v11, Ljava/util/Map;

    if-nez v12, :cond_3

    goto :goto_2

    .line 185
    :cond_3
    check-cast v11, Ljava/util/Map;

    invoke-interface {v11}, Ljava/util/Map;->values()Ljava/util/Collection;

    move-result-object v11

    invoke-interface {v11}, Ljava/util/Collection;->iterator()Ljava/util/Iterator;

    move-result-object v11

    :cond_4
    :goto_3
    invoke-interface {v11}, Ljava/util/Iterator;->hasNext()Z

    move-result v12

    if-eqz v12, :cond_1

    invoke-interface {v11}, Ljava/util/Iterator;->next()Ljava/lang/Object;

    move-result-object v12

    .line 187
    invoke-virtual {v3, v12}, Ljava/lang/Class;->isInstance(Ljava/lang/Object;)Z

    move-result v13

    if-nez v13, :cond_5

    if-eqz v0, :cond_5

    invoke-virtual {v0}, Ljava/lang/reflect/Field;->getDeclaringClass()Ljava/lang/Class;

    move-result-object v13

    invoke-virtual {v13, v12}, Ljava/lang/Class;->isInstance(Ljava/lang/Object;)Z

    move-result v13

    if-eqz v13, :cond_5

    .line 188
    invoke-virtual {v0, v12}, Ljava/lang/reflect/Field;->get(Ljava/lang/Object;)Ljava/lang/Object;

    move-result-object v12

    .line 190
    :cond_5
    invoke-virtual {v3, v12}, Ljava/lang/Class;->isInstance(Ljava/lang/Object;)Z

    move-result v13

    if-nez v13, :cond_6

    goto :goto_3

    .line 192
    :cond_6
    invoke-virtual {v8, v12}, Ljava/lang/reflect/Field;->get(Ljava/lang/Object;)Ljava/lang/Object;

    move-result-object v13

    .line 193
    instance-of v14, v13, Ljava/util/concurrent/Future;

    if-eqz v14, :cond_4

    check-cast v13, Ljava/util/concurrent/Future;

    .line 194
    invoke-interface {v13}, Ljava/util/concurrent/Future;->isDone()Z

    move-result v13

    if-nez v13, :cond_7

    goto :goto_3

    .line 195
    :cond_7
    invoke-virtual {v9, v12, v7}, Ljava/lang/reflect/Method;->invoke(Ljava/lang/Object;[Ljava/lang/Object;)Ljava/lang/Object;

    move-result-object v13

    if-nez v13, :cond_8

    goto :goto_3

    .line 197
    :cond_8
    invoke-virtual {v13}, Ljava/lang/Object;->getClass()Ljava/lang/Class;

    move-result-object v14

    invoke-virtual {v14}, Ljava/lang/Class;->getDeclaredFields()[Ljava/lang/reflect/Field;

    move-result-object v14

    array-length v15, v14

    move/from16 v16, v2

    :goto_4
    if-ge v2, v15, :cond_b

    aget-object v7, v14, v2

    .line 198
    invoke-virtual {v7}, Ljava/lang/reflect/Field;->getModifiers()I

    move-result v17

    invoke-static/range {v17 .. v17}, Ljava/lang/reflect/Modifier;->isStatic(I)Z

    move-result v17

    if-nez v17, :cond_a

    invoke-virtual {v7}, Ljava/lang/reflect/Field;->getType()Ljava/lang/Class;

    move-result-object v17

    invoke-static/range {v17 .. v17}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->isUndoStack(Ljava/lang/Class;)Z

    move-result v17

    if-nez v17, :cond_9

    goto :goto_5

    .line 199
    :cond_9
    invoke-virtual {v7, v4}, Ljava/lang/reflect/Field;->setAccessible(Z)V

    .line 200
    invoke-virtual {v13}, Ljava/lang/Object;->getClass()Ljava/lang/Class;

    move-result-object v0

    sput-object v0, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sUndoImpl:Ljava/lang/Class;

    .line 201
    sput-object v7, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sUndoStackF:Ljava/lang/reflect/Field;

    .line 202
    sput-object v8, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sUndoTask:Ljava/lang/reflect/Field;

    .line 203
    sput-object v9, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sUndoObj:Ljava/lang/reflect/Method;

    .line 204
    sput-object v12, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sUndoInfo:Ljava/lang/Object;

    .line 205
    invoke-virtual {v0}, Ljava/lang/Class;->getName()Ljava/lang/String;

    move-result-object v0

    invoke-virtual {v7}, Ljava/lang/reflect/Field;->getName()Ljava/lang/String;

    move-result-object v1

    new-instance v2, Ljava/lang/StringBuilder;

    const-string v3, "gboard undo: "

    invoke-direct {v2, v3}, Ljava/lang/StringBuilder;-><init>(Ljava/lang/String;)V

    invoke-virtual {v2, v0}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    const-string v0, "."

    invoke-virtual {v2, v0}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    invoke-virtual {v2, v1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    invoke-virtual {v2}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object v0

    const-string v1, "KashiPhrase"

    invoke-static {v1, v0}, Landroid/util/Log;->i(Ljava/lang/String;Ljava/lang/String;)I

    return v4

    :cond_a
    :goto_5
    add-int/lit8 v2, v2, 0x1

    const/4 v7, 0x0

    goto :goto_4

    :cond_b
    move/from16 v2, v16

    goto/16 :goto_3

    :goto_6
    add-int/lit8 v10, v10, 0x1

    move/from16 v2, v16

    const/4 v7, 0x0

    goto/16 :goto_1

    :cond_c
    move/from16 v16, v2

    return v16
.end method

.method private static hasFieldOf(Ljava/lang/Class;Ljava/lang/String;)Z
    .locals 4
    .annotation system Ldalvik/annotation/Signature;
        value = {
            "(",
            "Ljava/lang/Class<",
            "*>;",
            "Ljava/lang/String;",
            ")Z"
        }
    .end annotation

    .line 323
    invoke-virtual {p0}, Ljava/lang/Class;->getName()Ljava/lang/String;

    move-result-object v0

    const-string v1, "android."

    invoke-virtual {v0, v1}, Ljava/lang/String;->startsWith(Ljava/lang/String;)Z

    move-result v0

    const/4 v1, 0x0

    if-nez v0, :cond_2

    invoke-virtual {p0}, Ljava/lang/Class;->getName()Ljava/lang/String;

    move-result-object v0

    const-string v2, "java."

    invoke-virtual {v0, v2}, Ljava/lang/String;->startsWith(Ljava/lang/String;)Z

    move-result v0

    if-eqz v0, :cond_0

    goto :goto_1

    .line 324
    :cond_0
    invoke-virtual {p0}, Ljava/lang/Class;->getDeclaredFields()[Ljava/lang/reflect/Field;

    move-result-object p0

    array-length v0, p0

    move v2, v1

    :goto_0
    if-ge v2, v0, :cond_2

    aget-object v3, p0, v2

    .line 325
    invoke-virtual {v3}, Ljava/lang/reflect/Field;->getType()Ljava/lang/Class;

    move-result-object v3

    invoke-virtual {v3}, Ljava/lang/Class;->getName()Ljava/lang/String;

    move-result-object v3

    invoke-virtual {v3, p1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v3

    if-eqz v3, :cond_1

    const/4 p0, 0x1

    return p0

    :cond_1
    add-int/lit8 v2, v2, 0x1

    goto :goto_0

    :cond_2
    :goto_1
    return v1
.end method

.method private static holds(Ljava/lang/reflect/Field;Ljava/lang/Class;)Z
    .locals 1
    .annotation system Ldalvik/annotation/Signature;
        value = {
            "(",
            "Ljava/lang/reflect/Field;",
            "Ljava/lang/Class<",
            "*>;)Z"
        }
    .end annotation

    .annotation system Ldalvik/annotation/Throws;
        value = {
            Ljava/lang/Exception;
        }
    .end annotation

    .line 283
    sget-object v0, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sManager:Ljava/lang/Object;

    invoke-virtual {p0, v0}, Ljava/lang/reflect/Field;->get(Ljava/lang/Object;)Ljava/lang/Object;

    move-result-object p0

    if-eqz p0, :cond_0

    .line 284
    sget-object v0, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sWrapperClass:Ljava/lang/reflect/Field;

    invoke-virtual {v0, p0}, Ljava/lang/reflect/Field;->get(Ljava/lang/Object;)Ljava/lang/Object;

    move-result-object p0

    if-ne p0, p1, :cond_0

    const/4 p0, 0x1

    return p0

    :cond_0
    const/4 p0, 0x0

    return p0
.end method

.method static isGboard(Landroid/inputmethodservice/InputMethodService;)Z
    .locals 1

    .line 47
    const-string v0, "com.google.android.inputmethod.latin"

    invoke-virtual {p0}, Landroid/inputmethodservice/InputMethodService;->getPackageName()Ljava/lang/String;

    move-result-object p0

    invoke-virtual {v0, p0}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result p0

    return p0
.end method

.method private static isUndoStack(Ljava/lang/Class;)Z
    .locals 10
    .annotation system Ldalvik/annotation/Signature;
        value = {
            "(",
            "Ljava/lang/Class<",
            "*>;)Z"
        }
    .end annotation

    .line 215
    invoke-virtual {p0}, Ljava/lang/Class;->isPrimitive()Z

    move-result v0

    const/4 v1, 0x0

    if-nez v0, :cond_9

    invoke-virtual {p0}, Ljava/lang/Class;->isInterface()Z

    move-result v0

    if-nez v0, :cond_9

    invoke-virtual {p0}, Ljava/lang/Class;->getName()Ljava/lang/String;

    move-result-object v0

    const-string v2, "java."

    invoke-virtual {v0, v2}, Ljava/lang/String;->startsWith(Ljava/lang/String;)Z

    move-result v0

    if-nez v0, :cond_9

    .line 216
    invoke-virtual {p0}, Ljava/lang/Class;->getName()Ljava/lang/String;

    move-result-object v0

    const-string v2, "android."

    invoke-virtual {v0, v2}, Ljava/lang/String;->startsWith(Ljava/lang/String;)Z

    move-result v0

    if-eqz v0, :cond_0

    goto :goto_2

    .line 219
    :cond_0
    invoke-virtual {p0}, Ljava/lang/Class;->getDeclaredFields()[Ljava/lang/reflect/Field;

    move-result-object p0

    array-length v0, p0

    const/4 v2, 0x0

    move v4, v1

    move v5, v4

    move-object v3, v2

    :goto_0
    const/4 v6, 0x1

    if-ge v4, v0, :cond_7

    aget-object v7, p0, v4

    .line 220
    invoke-virtual {v7}, Ljava/lang/reflect/Field;->getModifiers()I

    move-result v8

    invoke-static {v8}, Ljava/lang/reflect/Modifier;->isStatic(I)Z

    move-result v8

    if-eqz v8, :cond_1

    goto :goto_1

    .line 221
    :cond_1
    invoke-virtual {v7}, Ljava/lang/reflect/Field;->getType()Ljava/lang/Class;

    move-result-object v8

    .line 222
    const-class v9, Ljava/lang/Integer;

    if-ne v8, v9, :cond_3

    if-eqz v3, :cond_2

    return v1

    :cond_2
    move-object v3, v7

    goto :goto_1

    .line 225
    :cond_3
    const-class v9, Landroid/view/inputmethod/EditorInfo;

    if-ne v8, v9, :cond_4

    move v5, v6

    goto :goto_1

    .line 227
    :cond_4
    const-class v6, Ljava/util/List;

    invoke-virtual {v6, v8}, Ljava/lang/Class;->isAssignableFrom(Ljava/lang/Class;)Z

    move-result v6

    if-eqz v6, :cond_6

    if-eqz v2, :cond_5

    return v1

    :cond_5
    move-object v2, v7

    :cond_6
    :goto_1
    add-int/lit8 v4, v4, 0x1

    goto :goto_0

    :cond_7
    if-eqz v2, :cond_9

    if-eqz v3, :cond_9

    if-nez v5, :cond_8

    goto :goto_2

    .line 233
    :cond_8
    invoke-virtual {v2, v6}, Ljava/lang/reflect/Field;->setAccessible(Z)V

    .line 234
    invoke-virtual {v3, v6}, Ljava/lang/reflect/Field;->setAccessible(Z)V

    .line 235
    sput-object v2, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sUndoList:Ljava/lang/reflect/Field;

    .line 236
    sput-object v3, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sUndoIdx:Ljava/lang/reflect/Field;

    return v6

    :cond_9
    :goto_2
    return v1
.end method

.method static synthetic lambda$findManager$0(Ljava/lang/Class;)Ljava/util/List;
    .locals 0

    .line 303
    new-instance p0, Ljava/util/ArrayList;

    invoke-direct {p0}, Ljava/util/ArrayList;-><init>()V

    return-object p0
.end method

.method private static match(Ljava/lang/Class;)Z
    .locals 13
    .annotation system Ldalvik/annotation/Signature;
        value = {
            "(",
            "Ljava/lang/Class<",
            "*>;)Z"
        }
    .end annotation

    .line 391
    invoke-virtual {p0}, Ljava/lang/Class;->getDeclaredMethods()[Ljava/lang/reflect/Method;

    move-result-object v0

    array-length v1, v0

    const/4 v2, 0x0

    move v3, v2

    :goto_0
    if-ge v3, v1, :cond_4

    aget-object v4, v0, v3

    .line 392
    invoke-virtual {v4}, Ljava/lang/reflect/Method;->getModifiers()I

    move-result v5

    invoke-static {v5}, Ljava/lang/reflect/Modifier;->isStatic(I)Z

    move-result v5

    if-eqz v5, :cond_3

    invoke-virtual {v4}, Ljava/lang/reflect/Method;->getReturnType()Ljava/lang/Class;

    move-result-object v5

    if-eq v5, p0, :cond_0

    goto :goto_2

    .line 393
    :cond_0
    invoke-virtual {v4}, Ljava/lang/reflect/Method;->getParameterTypes()[Ljava/lang/Class;

    move-result-object v5

    .line 394
    array-length v6, v5

    const/4 v7, 0x1

    if-ne v6, v7, :cond_3

    const-class v6, Landroid/os/Parcelable;

    aget-object v8, v5, v2

    invoke-virtual {v6, v8}, Ljava/lang/Class;->isAssignableFrom(Ljava/lang/Class;)Z

    move-result v6

    if-nez v6, :cond_1

    goto :goto_2

    .line 395
    :cond_1
    aget-object v5, v5, v2

    invoke-virtual {v5}, Ljava/lang/Class;->getDeclaredConstructors()[Ljava/lang/reflect/Constructor;

    move-result-object v5

    array-length v6, v5

    move v8, v2

    :goto_1
    if-ge v8, v6, :cond_3

    aget-object v9, v5, v8

    .line 396
    invoke-virtual {v9}, Ljava/lang/reflect/Constructor;->getParameterTypes()[Ljava/lang/Class;

    move-result-object v10

    .line 397
    array-length v11, v10

    const/4 v12, 0x4

    if-ne v11, v12, :cond_2

    aget-object v11, v10, v2

    sget-object v12, Ljava/lang/Integer;->TYPE:Ljava/lang/Class;

    if-ne v11, v12, :cond_2

    aget-object v11, v10, v7

    invoke-virtual {v11}, Ljava/lang/Class;->isEnum()Z

    move-result v11

    if-eqz v11, :cond_2

    const/4 v11, 0x2

    aget-object v11, v10, v11

    const-class v12, Ljava/lang/Object;

    if-ne v11, v12, :cond_2

    const/4 v11, 0x3

    aget-object v10, v10, v11

    sget-object v11, Ljava/lang/Integer;->TYPE:Ljava/lang/Class;

    if-ne v10, v11, :cond_2

    .line 399
    invoke-virtual {v4, v7}, Ljava/lang/reflect/Method;->setAccessible(Z)V

    .line 400
    invoke-virtual {v9, v7}, Ljava/lang/reflect/Constructor;->setAccessible(Z)V

    .line 401
    sput-object v4, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sFactory:Ljava/lang/reflect/Method;

    .line 402
    sput-object v9, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sKeyData:Ljava/lang/reflect/Constructor;

    return v7

    :cond_2
    add-int/lit8 v8, v8, 0x1

    goto :goto_1

    :cond_3
    :goto_2
    add-int/lit8 v3, v3, 0x1

    goto :goto_0

    :cond_4
    return v2
.end method

.method static openExtension(Landroid/inputmethodservice/InputMethodService;Ljava/lang/String;)Z
    .locals 1

    const/16 v0, -0x274a

    .line 74
    invoke-static {p0, p1, v0}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->send(Landroid/inputmethodservice/InputMethodService;Ljava/lang/String;I)Z

    move-result p0

    return p0
.end method

.method private static send(Landroid/inputmethodservice/InputMethodService;Ljava/lang/String;I)Z
    .locals 6

    const/4 v0, 0x0

    .line 253
    :try_start_0
    invoke-static {p0, p1}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->extension(Landroid/inputmethodservice/InputMethodService;Ljava/lang/String;)Ljava/lang/Class;

    move-result-object v1

    if-eqz v1, :cond_1

    .line 254
    invoke-static {p0}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->find(Landroid/inputmethodservice/InputMethodService;)Z

    move-result v2

    if-nez v2, :cond_0

    goto :goto_0

    .line 255
    :cond_0
    sget-object v2, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sKeyData:Ljava/lang/reflect/Constructor;

    invoke-static {p2}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;

    move-result-object v3

    const v4, 0x7fffffff

    invoke-static {v4}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;

    move-result-object v4

    const/4 v5, 0x0

    filled-new-array {v3, v5, v1, v4}, [Ljava/lang/Object;

    move-result-object v1

    invoke-virtual {v2, v1}, Ljava/lang/reflect/Constructor;->newInstance([Ljava/lang/Object;)Ljava/lang/Object;

    move-result-object v1

    .line 256
    sget-object v2, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sFactory:Ljava/lang/reflect/Method;

    filled-new-array {v1}, [Ljava/lang/Object;

    move-result-object v1

    invoke-virtual {v2, v5, v1}, Ljava/lang/reflect/Method;->invoke(Ljava/lang/Object;[Ljava/lang/Object;)Ljava/lang/Object;

    move-result-object v1

    .line 257
    sget-object v2, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sSink:Ljava/lang/reflect/Method;

    filled-new-array {v1}, [Ljava/lang/Object;

    move-result-object v1

    invoke-virtual {v2, p0, v1}, Ljava/lang/reflect/Method;->invoke(Ljava/lang/Object;[Ljava/lang/Object;)Ljava/lang/Object;
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    const/4 p0, 0x1

    return p0

    :cond_1
    :goto_0
    return v0

    :catchall_0
    move-exception p0

    .line 260
    new-instance v1, Ljava/lang/StringBuilder;

    const-string v2, "event "

    invoke-direct {v1, v2}, Ljava/lang/StringBuilder;-><init>(Ljava/lang/String;)V

    invoke-virtual {v1, p2}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    const-string p2, " "

    invoke-virtual {v1, p2}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    invoke-virtual {v1, p1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    invoke-virtual {v1}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object p1

    const-string p2, "KashiPhrase"

    invoke-static {p2, p1, p0}, Landroid/util/Log;->w(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    return v0
.end method

.method private static sendCode(Landroid/inputmethodservice/InputMethodService;ILjava/lang/Object;)Z
    .locals 4

    .line 242
    :try_start_0
    sget-object v0, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sKeyData:Ljava/lang/reflect/Constructor;

    invoke-static {p1}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;

    move-result-object v1

    const v2, 0x7fffffff

    invoke-static {v2}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;

    move-result-object v2

    const/4 v3, 0x0

    filled-new-array {v1, v3, p2, v2}, [Ljava/lang/Object;

    move-result-object p2

    invoke-virtual {v0, p2}, Ljava/lang/reflect/Constructor;->newInstance([Ljava/lang/Object;)Ljava/lang/Object;

    move-result-object p2

    .line 243
    sget-object v0, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sSink:Ljava/lang/reflect/Method;

    sget-object v1, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sFactory:Ljava/lang/reflect/Method;

    filled-new-array {p2}, [Ljava/lang/Object;

    move-result-object p2

    invoke-virtual {v1, v3, p2}, Ljava/lang/reflect/Method;->invoke(Ljava/lang/Object;[Ljava/lang/Object;)Ljava/lang/Object;

    move-result-object p2

    filled-new-array {p2}, [Ljava/lang/Object;

    move-result-object p2

    invoke-virtual {v0, p0, p2}, Ljava/lang/reflect/Method;->invoke(Ljava/lang/Object;[Ljava/lang/Object;)Ljava/lang/Object;
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    const/4 p0, 0x1

    return p0

    :catchall_0
    move-exception p0

    .line 246
    new-instance p2, Ljava/lang/StringBuilder;

    const-string v0, "event "

    invoke-direct {p2, v0}, Ljava/lang/StringBuilder;-><init>(Ljava/lang/String;)V

    invoke-virtual {p2, p1}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    invoke-virtual {p2}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object p1

    const-string p2, "KashiPhrase"

    invoke-static {p2, p1, p0}, Landroid/util/Log;->w(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    const/4 p0, 0x0

    return p0
.end method

.method static sendImeKey(Landroid/inputmethodservice/InputMethodService;I)Z
    .locals 13

    .line 53
    :try_start_0
    invoke-static {}, Landroid/os/SystemClock;->uptimeMillis()J

    move-result-wide v1

    .line 54
    new-instance v0, Landroid/view/KeyEvent;
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_1

    const/4 v11, 0x0

    const/16 v12, 0x101

    const/4 v5, 0x0

    const/4 v7, 0x0

    const/4 v8, 0x0

    const/4 v9, -0x1

    const/4 v10, 0x0

    move-wide v3, v1

    move v6, p1

    :try_start_1
    invoke-direct/range {v0 .. v12}, Landroid/view/KeyEvent;-><init>(JJIIIIIIII)V

    move-object p1, v0

    .line 56
    new-instance v0, Landroid/view/KeyEvent;

    const/4 v11, 0x0

    const/16 v12, 0x101

    const/4 v5, 0x1

    const/4 v7, 0x0

    const/4 v8, 0x0

    const/4 v9, -0x1

    const/4 v10, 0x0

    move-wide v3, v1

    invoke-direct/range {v0 .. v12}, Landroid/view/KeyEvent;-><init>(JJIIIIIIII)V

    .line 58
    invoke-virtual {p0, v6, p1}, Landroid/inputmethodservice/InputMethodService;->onKeyDown(ILandroid/view/KeyEvent;)Z

    move-result p1

    .line 59
    invoke-virtual {p0, v6, v0}, Landroid/inputmethodservice/InputMethodService;->onKeyUp(ILandroid/view/KeyEvent;)Z

    move-result p0
    :try_end_1
    .catchall {:try_start_1 .. :try_end_1} :catchall_0

    or-int/2addr p0, p1

    return p0

    :catchall_0
    move-exception v0

    goto :goto_0

    :catchall_1
    move-exception v0

    move v6, p1

    :goto_0
    move-object p0, v0

    .line 62
    new-instance p1, Ljava/lang/StringBuilder;

    const-string v0, "key "

    invoke-direct {p1, v0}, Ljava/lang/StringBuilder;-><init>(Ljava/lang/String;)V

    invoke-virtual {p1, v6}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;

    invoke-virtual {p1}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object p1

    const-string v0, "KashiPhrase"

    invoke-static {v0, p1, p0}, Landroid/util/Log;->w(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    const/4 p0, 0x0

    return p0
.end method

.method private static slotsHolding(Landroid/inputmethodservice/InputMethodService;Ljava/lang/Class;)Ljava/util/List;
    .locals 3
    .annotation system Ldalvik/annotation/Signature;
        value = {
            "(",
            "Landroid/inputmethodservice/InputMethodService;",
            "Ljava/lang/Class<",
            "*>;)",
            "Ljava/util/List<",
            "Ljava/lang/reflect/Field;",
            ">;"
        }
    .end annotation

    .annotation system Ldalvik/annotation/Throws;
        value = {
            Ljava/lang/Exception;
        }
    .end annotation

    .line 274
    new-instance v0, Ljava/util/ArrayList;

    invoke-direct {v0}, Ljava/util/ArrayList;-><init>()V

    .line 275
    invoke-static {p0}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->findManager(Landroid/inputmethodservice/InputMethodService;)Z

    move-result p0

    if-nez p0, :cond_0

    goto :goto_1

    .line 276
    :cond_0
    sget-object p0, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sSlots:Ljava/util/List;

    invoke-interface {p0}, Ljava/util/List;->iterator()Ljava/util/Iterator;

    move-result-object p0

    :cond_1
    :goto_0
    invoke-interface {p0}, Ljava/util/Iterator;->hasNext()Z

    move-result v1

    if-eqz v1, :cond_2

    invoke-interface {p0}, Ljava/util/Iterator;->next()Ljava/lang/Object;

    move-result-object v1

    check-cast v1, Ljava/lang/reflect/Field;

    .line 277
    sget-object v2, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sStale:Ljava/util/Set;

    invoke-interface {v2, v1}, Ljava/util/Set;->contains(Ljava/lang/Object;)Z

    move-result v2

    if-nez v2, :cond_1

    invoke-static {v1, p1}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->holds(Ljava/lang/reflect/Field;Ljava/lang/Class;)Z

    move-result v2

    if-eqz v2, :cond_1

    invoke-interface {v0, v1}, Ljava/util/List;->add(Ljava/lang/Object;)Z

    goto :goto_0

    :cond_2
    :goto_1
    return-object v0
.end method

.method static toggleExtension(Landroid/inputmethodservice/InputMethodService;Ljava/lang/String;)Z
    .locals 8

    const/16 v0, -0x274a

    .line 88
    :try_start_0
    invoke-static {p0, p1}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->extension(Landroid/inputmethodservice/InputMethodService;Ljava/lang/String;)Ljava/lang/Class;

    move-result-object v1

    const/4 v2, 0x0

    if-eqz v1, :cond_6

    .line 89
    invoke-static {p0}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->find(Landroid/inputmethodservice/InputMethodService;)Z

    move-result v3

    if-nez v3, :cond_0

    goto :goto_2

    .line 90
    :cond_0
    invoke-static {p0, v1}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->slotsHolding(Landroid/inputmethodservice/InputMethodService;Ljava/lang/Class;)Ljava/util/List;

    move-result-object v3

    .line 91
    invoke-interface {v3}, Ljava/util/List;->isEmpty()Z

    move-result v4

    if-eqz v4, :cond_1

    invoke-static {p0, p1, v0}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->send(Landroid/inputmethodservice/InputMethodService;Ljava/lang/String;I)Z

    move-result p0

    return p0

    :cond_1
    const/16 v4, -0x274c

    .line 92
    invoke-static {p0, p1, v4}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->send(Landroid/inputmethodservice/InputMethodService;Ljava/lang/String;I)Z

    .line 94
    invoke-interface {v3}, Ljava/util/List;->iterator()Ljava/util/Iterator;

    move-result-object v3

    move v4, v2

    :goto_0
    invoke-interface {v3}, Ljava/util/Iterator;->hasNext()Z

    move-result v5

    const/4 v6, 0x1

    if-eqz v5, :cond_3

    invoke-interface {v3}, Ljava/util/Iterator;->next()Ljava/lang/Object;

    move-result-object v5

    check-cast v5, Ljava/lang/reflect/Field;

    .line 95
    invoke-static {v5, v1}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->holds(Ljava/lang/reflect/Field;Ljava/lang/Class;)Z

    move-result v7

    if-eqz v7, :cond_2

    sget-object v6, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sStale:Ljava/util/Set;

    invoke-interface {v6, v5}, Ljava/util/Set;->add(Ljava/lang/Object;)Z

    goto :goto_0

    :cond_2
    move v4, v6

    goto :goto_0

    :cond_3
    if-nez v4, :cond_5

    .line 97
    invoke-static {p0, p1, v0}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->send(Landroid/inputmethodservice/InputMethodService;Ljava/lang/String;I)Z

    move-result p0
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    if-eqz p0, :cond_4

    goto :goto_1

    :cond_4
    return v2

    :cond_5
    :goto_1
    return v6

    :cond_6
    :goto_2
    return v2

    :catchall_0
    move-exception v1

    .line 99
    new-instance v2, Ljava/lang/StringBuilder;

    const-string v3, "toggle "

    invoke-direct {v2, v3}, Ljava/lang/StringBuilder;-><init>(Ljava/lang/String;)V

    invoke-virtual {v2, p1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    invoke-virtual {v2}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object v2

    const-string v3, "KashiPhrase"

    invoke-static {v3, v2, v1}, Landroid/util/Log;->w(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    .line 100
    invoke-static {p0, p1, v0}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->send(Landroid/inputmethodservice/InputMethodService;Ljava/lang/String;I)Z

    move-result p0

    return p0
.end method

.method static undo(Landroid/inputmethodservice/InputMethodService;Z)Z
    .locals 1

    .line 137
    invoke-static {p0, p1}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->undoState(Landroid/inputmethodservice/InputMethodService;Z)I

    move-result v0

    if-ltz v0, :cond_2

    invoke-static {p0}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->find(Landroid/inputmethodservice/InputMethodService;)Z

    move-result v0

    if-nez v0, :cond_0

    goto :goto_1

    :cond_0
    if-eqz p1, :cond_1

    const/16 p1, -0x27a3

    goto :goto_0

    :cond_1
    const/16 p1, -0x273d

    :goto_0
    const/4 v0, 0x0

    .line 138
    invoke-static {p0, p1, v0}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sendCode(Landroid/inputmethodservice/InputMethodService;ILjava/lang/Object;)Z

    move-result p0

    return p0

    :cond_2
    :goto_1
    const/4 p0, 0x0

    return p0
.end method

.method private static undoStack(Landroid/inputmethodservice/InputMethodService;)Ljava/lang/Object;
    .locals 6
    .annotation system Ldalvik/annotation/Throws;
        value = {
            Ljava/lang/Exception;
        }
    .end annotation

    .line 142
    invoke-static {p0}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->isGboard(Landroid/inputmethodservice/InputMethodService;)Z

    move-result v0

    const/4 v1, 0x0

    if-nez v0, :cond_0

    return-object v1

    .line 143
    :cond_0
    invoke-virtual {p0}, Ljava/lang/Object;->getClass()Ljava/lang/Class;

    move-result-object v0

    invoke-virtual {v0}, Ljava/lang/Class;->getClassLoader()Ljava/lang/ClassLoader;

    move-result-object v0

    .line 144
    sget-object v2, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sUndoFor:Ljava/lang/ClassLoader;

    if-eq v2, v0, :cond_1

    .line 145
    sput-object v0, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sUndoFor:Ljava/lang/ClassLoader;

    .line 146
    sput-object v1, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sUndoInfo:Ljava/lang/Object;

    const-wide/16 v2, 0x0

    .line 147
    sput-wide v2, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sUndoRetry:J

    .line 149
    :cond_1
    sget-object v2, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sUndoInfo:Ljava/lang/Object;

    if-nez v2, :cond_3

    .line 150
    invoke-static {}, Landroid/os/SystemClock;->uptimeMillis()J

    move-result-wide v2

    .line 151
    sget-wide v4, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sUndoRetry:J

    cmp-long v4, v2, v4

    if-gez v4, :cond_2

    return-object v1

    :cond_2
    const-wide/16 v4, 0xbb8

    add-long/2addr v2, v4

    .line 152
    sput-wide v2, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sUndoRetry:J

    .line 153
    invoke-static {p0, v0}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->findUndo(Landroid/inputmethodservice/InputMethodService;Ljava/lang/ClassLoader;)Z

    move-result p0

    if-nez p0, :cond_3

    return-object v1

    .line 155
    :cond_3
    sget-object p0, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sUndoTask:Ljava/lang/reflect/Field;

    sget-object v0, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sUndoInfo:Ljava/lang/Object;

    invoke-virtual {p0, v0}, Ljava/lang/reflect/Field;->get(Ljava/lang/Object;)Ljava/lang/Object;

    move-result-object p0

    .line 156
    instance-of v0, p0, Ljava/util/concurrent/Future;

    if-eqz v0, :cond_4

    move-object v0, p0

    check-cast v0, Ljava/util/concurrent/Future;

    invoke-interface {v0}, Ljava/util/concurrent/Future;->isDone()Z

    move-result v0

    if-nez v0, :cond_4

    return-object v1

    :cond_4
    if-nez p0, :cond_5

    return-object v1

    .line 158
    :cond_5
    sget-object p0, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sUndoObj:Ljava/lang/reflect/Method;

    sget-object v0, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sUndoInfo:Ljava/lang/Object;

    invoke-virtual {p0, v0, v1}, Ljava/lang/reflect/Method;->invoke(Ljava/lang/Object;[Ljava/lang/Object;)Ljava/lang/Object;

    move-result-object p0

    .line 159
    sget-object v0, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sUndoImpl:Ljava/lang/Class;

    invoke-virtual {v0, p0}, Ljava/lang/Class;->isInstance(Ljava/lang/Object;)Z

    move-result v0

    if-eqz v0, :cond_6

    sget-object v0, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sUndoStackF:Ljava/lang/reflect/Field;

    invoke-virtual {v0, p0}, Ljava/lang/reflect/Field;->get(Ljava/lang/Object;)Ljava/lang/Object;

    move-result-object p0

    return-object p0

    :cond_6
    return-object v1
.end method

.method static undoState(Landroid/inputmethodservice/InputMethodService;Z)I
    .locals 4

    const/4 v0, -0x1

    .line 122
    :try_start_0
    invoke-static {p0}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->undoStack(Landroid/inputmethodservice/InputMethodService;)Ljava/lang/Object;

    move-result-object p0

    if-nez p0, :cond_0

    return v0

    .line 124
    :cond_0
    sget-object v1, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sUndoIdx:Ljava/lang/reflect/Field;

    invoke-virtual {v1, p0}, Ljava/lang/reflect/Field;->get(Ljava/lang/Object;)Ljava/lang/Object;

    move-result-object v1

    check-cast v1, Ljava/lang/Integer;

    .line 125
    sget-object v2, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sUndoList:Ljava/lang/reflect/Field;

    invoke-virtual {v2, p0}, Ljava/lang/reflect/Field;->get(Ljava/lang/Object;)Ljava/lang/Object;

    move-result-object p0

    const/4 v2, 0x0

    if-eqz v1, :cond_4

    .line 126
    instance-of v3, p0, Ljava/util/List;

    if-nez v3, :cond_1

    goto :goto_1

    .line 127
    :cond_1
    check-cast p0, Ljava/util/List;

    invoke-interface {p0}, Ljava/util/List;->size()I

    move-result p0

    .line 128
    invoke-virtual {v1}, Ljava/lang/Integer;->intValue()I

    move-result v3

    if-ltz v3, :cond_4

    invoke-virtual {v1}, Ljava/lang/Integer;->intValue()I

    move-result v3

    if-lt v3, p0, :cond_2

    goto :goto_1

    :cond_2
    const/4 v3, 0x1

    if-eqz p1, :cond_3

    .line 129
    invoke-virtual {v1}, Ljava/lang/Integer;->intValue()I

    move-result p1

    add-int/2addr p1, v3

    if-ge p1, p0, :cond_4

    goto :goto_0

    :cond_3
    invoke-virtual {v1}, Ljava/lang/Integer;->intValue()I

    move-result p0
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    if-lt p0, v3, :cond_4

    :goto_0
    return v3

    :cond_4
    :goto_1
    return v2

    :catchall_0
    return v0
.end method

.method static switchLanguage(Landroid/inputmethodservice/InputMethodService;)Z
    .locals 2

    invoke-static {p0}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->isGboard(Landroid/inputmethodservice/InputMethodService;)Z

    move-result v0

    if-eqz v0, :cond_0

    invoke-static {p0}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->find(Landroid/inputmethodservice/InputMethodService;)Z

    move-result v0

    if-eqz v0, :cond_0

    const/16 v0, -0x271b

    const/4 v1, 0x0

    invoke-static {p0, v0, v1}, Lcom/kashi/imebar/phrase/KashiGboardCalls;->sendCode(Landroid/inputmethodservice/InputMethodService;ILjava/lang/Object;)Z

    move-result v0

    return v0

    :cond_0
    const/4 v0, 0x0

    return v0
.end method
