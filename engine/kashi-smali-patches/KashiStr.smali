.class public final Lcom/kashi/imebar/phrase/KashiStr;
.super Ljava/lang/Object;
.source "KashiStr.java"


# static fields
.field private static final LANGS:[Ljava/lang/String;

.field private static final T:Ljava/util/Map;
    .annotation system Ldalvik/annotation/Signature;
        value = {
            "Ljava/util/Map<",
            "Ljava/lang/String;",
            "[",
            "Ljava/lang/String;",
            ">;"
        }
    .end annotation
.end field


# direct methods
.method static constructor <clinit>()V
    .locals 13

    .line 15
    const-string v10, "zh-CN"

    const-string v11, "zh-TW"

    const-string v0, "en"

    const-string v1, "ar"

    const-string v2, "de"

    const-string v3, "es"

    const-string v4, "fa"

    const-string v5, "in"

    const-string v6, "pt"

    const-string v7, "ru"

    const-string v8, "uk"

    const-string v9, "vi"

    filled-new-array/range {v0 .. v11}, [Ljava/lang/String;

    move-result-object v0

    sput-object v0, Lcom/kashi/imebar/phrase/KashiStr;->LANGS:[Ljava/lang/String;

    .line 16
    new-instance v0, Ljava/util/HashMap;

    invoke-direct {v0}, Ljava/util/HashMap;-><init>()V

    sput-object v0, Lcom/kashi/imebar/phrase/KashiStr;->T:Ljava/util/Map;

    .line 23
    const-string v11, "\u8868\u60c5"

    const-string v12, "\u8868\u60c5\u7b26\u865f"

    const-string v1, "Emoji"

    const-string v2, "\u0631\u0645\u0648\u0632 \u062a\u0639\u0628\u064a\u0631\u064a\u0629"

    const-string v3, "Emoji"

    const-string v4, "Emoji"

    const-string v5, "\u0627\u06cc\u0645\u0648\u062c\u06cc"

    const-string v6, "Emoji"

    const-string v7, "Emoji"

    const-string v8, "\u042d\u043c\u043e\u0434\u0437\u0438"

    const-string v9, "\u0415\u043c\u043e\u0434\u0437\u0456"

    const-string v10, "Bi\u1ec3u t\u01b0\u1ee3ng c\u1ea3m x\u00fac"

    filled-new-array/range {v1 .. v12}, [Ljava/lang/String;

    move-result-object v0

    invoke-static {v0}, Lcom/kashi/imebar/phrase/KashiStr;->put([Ljava/lang/String;)V

    .line 25
    const-string v11, "\u7ffb\u8bd1"

    const-string v12, "\u7ffb\u8b6f"

    const-string v1, "Translate"

    const-string v2, "\u062a\u0631\u062c\u0645\u0629"

    const-string v3, "\u00dcbersetzen"

    const-string v4, "Traducir"

    const-string v5, "\u062a\u0631\u062c\u0645\u0647"

    const-string v6, "Terjemahkan"

    const-string v7, "Traduzir"

    const-string v8, "\u041f\u0435\u0440\u0435\u0432\u0435\u0441\u0442\u0438"

    const-string v9, "\u041f\u0435\u0440\u0435\u043a\u043b\u0430\u0441\u0442\u0438"

    const-string v10, "D\u1ecbch"

    filled-new-array/range {v1 .. v12}, [Ljava/lang/String;

    move-result-object v0

    invoke-static {v0}, Lcom/kashi/imebar/phrase/KashiStr;->put([Ljava/lang/String;)V

    .line 27
    const-string v11, "\u6536\u8d77\u952e\u76d8"

    const-string v12, "\u96b1\u85cf\u9375\u76e4"

    const-string v1, "Hide keyboard"

    const-string v2, "\u0625\u062e\u0641\u0627\u0621 \u0644\u0648\u062d\u0629 \u0627\u0644\u0645\u0641\u0627\u062a\u064a\u062d"

    const-string v3, "Tastatur ausblenden"

    const-string v4, "Ocultar teclado"

    const-string v5, "\u067e\u0646\u0647\u0627\u0646 \u06a9\u0631\u062f\u0646 \u0635\u0641\u062d\u0647\u200c\u06a9\u0644\u06cc\u062f"

    const-string v6, "Sembunyikan keyboard"

    const-string v7, "Ocultar teclado"

    const-string v8, "\u0421\u043a\u0440\u044b\u0442\u044c \u043a\u043b\u0430\u0432\u0438\u0430\u0442\u0443\u0440\u0443"

    const-string v9, "\u0421\u0445\u043e\u0432\u0430\u0442\u0438 \u043a\u043b\u0430\u0432\u0456\u0430\u0442\u0443\u0440\u0443"

    const-string v10, "\u1ea8n b\u00e0n ph\u00edm"

    filled-new-array/range {v1 .. v12}, [Ljava/lang/String;

    move-result-object v0

    invoke-static {v0}, Lcom/kashi/imebar/phrase/KashiStr;->put([Ljava/lang/String;)V

    .line 30
    const-string v11, "\u7c98\u8d34"

    const-string v12, "\u8cbc\u4e0a"

    const-string v1, "Paste"

    const-string v2, "\u0644\u0635\u0642"

    const-string v3, "Einf\u00fcgen"

    const-string v4, "Pegar"

    const-string v5, "\u062c\u0627\u06cc\u200c\u06af\u0630\u0627\u0631\u06cc"

    const-string v6, "Tempel"

    const-string v7, "Colar"

    const-string v8, "\u0412\u0441\u0442\u0430\u0432\u0438\u0442\u044c"

    const-string v9, "\u0412\u0441\u0442\u0430\u0432\u0438\u0442\u0438"

    const-string v10, "D\u00e1n"

    filled-new-array/range {v1 .. v12}, [Ljava/lang/String;

    move-result-object v0

    invoke-static {v0}, Lcom/kashi/imebar/phrase/KashiStr;->put([Ljava/lang/String;)V

    .line 32
    const-string v11, "\u590d\u5236"

    const-string v12, "\u8907\u88fd"

    const-string v1, "Copy"

    const-string v2, "\u0646\u0633\u062e"

    const-string v3, "Kopieren"

    const-string v4, "Copiar"

    const-string v5, "\u06a9\u067e\u06cc"

    const-string v6, "Salin"

    const-string v7, "Copiar"

    const-string v8, "\u041a\u043e\u043f\u0438\u0440\u043e\u0432\u0430\u0442\u044c"

    const-string v9, "\u041a\u043e\u043f\u0456\u044e\u0432\u0430\u0442\u0438"

    const-string v10, "Sao ch\u00e9p"

    filled-new-array/range {v1 .. v12}, [Ljava/lang/String;

    move-result-object v0

    invoke-static {v0}, Lcom/kashi/imebar/phrase/KashiStr;->put([Ljava/lang/String;)V

    .line 34
    const-string v11, "\u526a\u5207"

    const-string v12, "\u526a\u4e0b"

    const-string v1, "Cut"

    const-string v2, "\u0642\u0635"

    const-string v3, "Ausschneiden"

    const-string v4, "Cortar"

    const-string v5, "\u0628\u0631\u0634"

    const-string v6, "Potong"

    const-string v7, "Recortar"

    const-string v8, "\u0412\u044b\u0440\u0435\u0437\u0430\u0442\u044c"

    const-string v9, "\u0412\u0438\u0440\u0456\u0437\u0430\u0442\u0438"

    const-string v10, "C\u1eaft"

    filled-new-array/range {v1 .. v12}, [Ljava/lang/String;

    move-result-object v0

    invoke-static {v0}, Lcom/kashi/imebar/phrase/KashiStr;->put([Ljava/lang/String;)V

    .line 36
    const-string v11, "\u5168\u9009"

    const-string v12, "\u5168\u9078"

    const-string v1, "Select all"

    const-string v2, "\u062a\u062d\u062f\u064a\u062f \u0627\u0644\u0643\u0644"

    const-string v3, "Alles ausw\u00e4hlen"

    const-string v4, "Seleccionar todo"

    const-string v5, "\u0627\u0646\u062a\u062e\u0627\u0628 \u0647\u0645\u0647"

    const-string v6, "Pilih semua"

    const-string v7, "Selecionar tudo"

    const-string v8, "\u0412\u044b\u0431\u0440\u0430\u0442\u044c \u0432\u0441\u0435"

    const-string v9, "\u0412\u0438\u0431\u0440\u0430\u0442\u0438 \u0432\u0441\u0435"

    const-string v10, "Ch\u1ecdn t\u1ea5t c\u1ea3"

    filled-new-array/range {v1 .. v12}, [Ljava/lang/String;

    move-result-object v0

    invoke-static {v0}, Lcom/kashi/imebar/phrase/KashiStr;->put([Ljava/lang/String;)V

    .line 38
    const-string v11, "\u64a4\u9500"

    const-string v12, "\u5fa9\u539f"

    const-string v1, "Undo"

    const-string v2, "\u062a\u0631\u0627\u062c\u0639"

    const-string v3, "R\u00fcckg\u00e4ngig"

    const-string v4, "Deshacer"

    const-string v5, "\u0648\u0627\u06af\u0631\u062f"

    const-string v6, "Urungkan"

    const-string v7, "Desfazer"

    const-string v8, "\u041e\u0442\u043c\u0435\u043d\u0438\u0442\u044c"

    const-string v9, "\u0421\u043a\u0430\u0441\u0443\u0432\u0430\u0442\u0438"

    const-string v10, "Ho\u00e0n t\u00e1c"

    filled-new-array/range {v1 .. v12}, [Ljava/lang/String;

    move-result-object v0

    invoke-static {v0}, Lcom/kashi/imebar/phrase/KashiStr;->put([Ljava/lang/String;)V

    .line 40
    const-string v11, "\u91cd\u505a"

    const-string v12, "\u91cd\u505a"

    const-string v1, "Redo"

    const-string v2, "\u0625\u0639\u0627\u062f\u0629"

    const-string v3, "Wiederholen"

    const-string v4, "Rehacer"

    const-string v5, "\u0627\u0632\u0646\u0648"

    const-string v6, "Ulangi"

    const-string v7, "Refazer"

    const-string v8, "\u041f\u043e\u0432\u0442\u043e\u0440\u0438\u0442\u044c"

    const-string v9, "\u041f\u043e\u0432\u0442\u043e\u0440\u0438\u0442\u0438"

    const-string v10, "L\u00e0m l\u1ea1i"

    filled-new-array/range {v1 .. v12}, [Ljava/lang/String;

    move-result-object v0

    invoke-static {v0}, Lcom/kashi/imebar/phrase/KashiStr;->put([Ljava/lang/String;)V

    .line 42
    const-string v11, "\u8df3\u5230\u5f00\u5934"

    const-string v12, "\u8df3\u81f3\u958b\u982d"

    const-string v1, "Jump to start"

    const-string v2, "\u0627\u0644\u0627\u0646\u062a\u0642\u0627\u0644 \u0625\u0644\u0649 \u0627\u0644\u0628\u062f\u0627\u064a\u0629"

    const-string v3, "Zum Anfang"

    const-string v4, "Ir al inicio"

    const-string v5, "\u0631\u0641\u062a\u0646 \u0628\u0647 \u0627\u0628\u062a\u062f\u0627"

    const-string v6, "Lompat ke awal"

    const-string v7, "Ir para o in\u00edcio"

    const-string v8, "\u0412 \u043d\u0430\u0447\u0430\u043b\u043e"

    const-string v9, "\u041d\u0430 \u043f\u043e\u0447\u0430\u0442\u043e\u043a"

    const-string v10, "V\u1ec1 \u0111\u1ea7u"

    filled-new-array/range {v1 .. v12}, [Ljava/lang/String;

    move-result-object v0

    invoke-static {v0}, Lcom/kashi/imebar/phrase/KashiStr;->put([Ljava/lang/String;)V

    .line 44
    const-string v11, "\u8df3\u5230\u672b\u5c3e"

    const-string v12, "\u8df3\u81f3\u7d50\u5c3e"

    const-string v1, "Jump to end"

    const-string v2, "\u0627\u0644\u0627\u0646\u062a\u0642\u0627\u0644 \u0625\u0644\u0649 \u0627\u0644\u0646\u0647\u0627\u064a\u0629"

    const-string v3, "Zum Ende"

    const-string v4, "Ir al final"

    const-string v5, "\u0631\u0641\u062a\u0646 \u0628\u0647 \u0627\u0646\u062a\u0647\u0627"

    const-string v6, "Lompat ke akhir"

    const-string v7, "Ir para o final"

    const-string v8, "\u0412 \u043a\u043e\u043d\u0435\u0446"

    const-string v9, "\u0423 \u043a\u0456\u043d\u0435\u0446\u044c"

    const-string v10, "V\u1ec1 cu\u1ed1i"

    filled-new-array/range {v1 .. v12}, [Ljava/lang/String;

    move-result-object v0

    invoke-static {v0}, Lcom/kashi/imebar/phrase/KashiStr;->put([Ljava/lang/String;)V

    .line 46
    const-string v11, "\u6e05\u7a7a\u6587\u672c"

    const-string v12, "\u6e05\u9664\u6587\u5b57"

    const-string v1, "Clear text"

    const-string v2, "\u0645\u0633\u062d \u0627\u0644\u0646\u0635"

    const-string v3, "Text l\u00f6schen"

    const-string v4, "Borrar texto"

    const-string v5, "\u067e\u0627\u06a9 \u06a9\u0631\u062f\u0646 \u0645\u062a\u0646"

    const-string v6, "Hapus teks"

    const-string v7, "Limpar texto"

    const-string v8, "\u041e\u0447\u0438\u0441\u0442\u0438\u0442\u044c \u0442\u0435\u043a\u0441\u0442"

    const-string v9, "\u041e\u0447\u0438\u0441\u0442\u0438\u0442\u0438 \u0442\u0435\u043a\u0441\u0442"

    const-string v10, "X\u00f3a v\u0103n b\u1ea3n"

    filled-new-array/range {v1 .. v12}, [Ljava/lang/String;

    move-result-object v0

    invoke-static {v0}, Lcom/kashi/imebar/phrase/KashiStr;->put([Ljava/lang/String;)V

    .line 48
    const-string v11, "\u590d\u5236 / \u7c98\u8d34"

    const-string v12, "\u8907\u88fd / \u8cbc\u4e0a"

    const-string v1, "Copy / Paste"

    const-string v2, "\u0646\u0633\u062e / \u0644\u0635\u0642"

    const-string v3, "Kopieren / Einf\u00fcgen"

    const-string v4, "Copiar / Pegar"

    const-string v5, "\u06a9\u067e\u06cc / \u062c\u0627\u06cc\u200c\u06af\u0630\u0627\u0631\u06cc"

    const-string v6, "Salin / Tempel"

    const-string v7, "Copiar / Colar"

    const-string v8, "\u041a\u043e\u043f\u0438\u0440\u043e\u0432\u0430\u0442\u044c / \u0412\u0441\u0442\u0430\u0432\u0438\u0442\u044c"

    const-string v9, "\u041a\u043e\u043f\u0456\u044e\u0432\u0430\u0442\u0438 / \u0412\u0441\u0442\u0430\u0432\u0438\u0442\u0438"

    const-string v10, "Sao ch\u00e9p / D\u00e1n"

    filled-new-array/range {v1 .. v12}, [Ljava/lang/String;

    move-result-object v0

    invoke-static {v0}, Lcom/kashi/imebar/phrase/KashiStr;->put([Ljava/lang/String;)V

    .line 51
    const-string v11, "\u7f6e\u9876"

    const-string v12, "\u7f6e\u9802"

    const-string v1, "Pin"

    const-string v2, "\u062a\u062b\u0628\u064a\u062a"

    const-string v3, "Anheften"

    const-string v4, "Fijar"

    const-string v5, "\u0633\u0646\u062c\u0627\u0642 \u06a9\u0631\u062f\u0646"

    const-string v6, "Sematkan"

    const-string v7, "Fixar"

    const-string v8, "\u0417\u0430\u043a\u0440\u0435\u043f\u0438\u0442\u044c"

    const-string v9, "\u0417\u0430\u043a\u0440\u0456\u043f\u0438\u0442\u0438"

    const-string v10, "Ghim"

    filled-new-array/range {v1 .. v12}, [Ljava/lang/String;

    move-result-object v0

    invoke-static {v0}, Lcom/kashi/imebar/phrase/KashiStr;->put([Ljava/lang/String;)V

    .line 53
    const-string v11, "\u53d6\u6d88\u7f6e\u9876"

    const-string v12, "\u53d6\u6d88\u7f6e\u9802"

    const-string v1, "Unpin"

    const-string v2, "\u0625\u0644\u063a\u0627\u0621 \u0627\u0644\u062a\u062b\u0628\u064a\u062a"

    const-string v3, "Losl\u00f6sen"

    const-string v4, "Desfijar"

    const-string v5, "\u0628\u0631\u062f\u0627\u0634\u062a\u0646 \u0633\u0646\u062c\u0627\u0642"

    const-string v6, "Lepas sematan"

    const-string v7, "Desafixar"

    const-string v8, "\u041e\u0442\u043a\u0440\u0435\u043f\u0438\u0442\u044c"

    const-string v9, "\u0412\u0456\u0434\u043a\u0440\u0456\u043f\u0438\u0442\u0438"

    const-string v10, "B\u1ecf ghim"

    filled-new-array/range {v1 .. v12}, [Ljava/lang/String;

    move-result-object v0

    invoke-static {v0}, Lcom/kashi/imebar/phrase/KashiStr;->put([Ljava/lang/String;)V

    .line 55
    const-string v11, "\u8bbe\u7f6e"

    const-string v12, "\u8a2d\u5b9a"

    const-string v1, "Settings"

    const-string v2, "\u0627\u0644\u0625\u0639\u062f\u0627\u062f\u0627\u062a"

    const-string v3, "Einstellungen"

    const-string v4, "Ajustes"

    const-string v5, "\u062a\u0646\u0638\u06cc\u0645\u0627\u062a"

    const-string v6, "Setelan"

    const-string v7, "Configura\u00e7\u00f5es"

    const-string v8, "\u041d\u0430\u0441\u0442\u0440\u043e\u0439\u043a\u0438"

    const-string v9, "\u041d\u0430\u043b\u0430\u0448\u0442\u0443\u0432\u0430\u043d\u043d\u044f"

    const-string v10, "C\u00e0i \u0111\u1eb7t"

    filled-new-array/range {v1 .. v12}, [Ljava/lang/String;

    move-result-object v0

    invoke-static {v0}, Lcom/kashi/imebar/phrase/KashiStr;->put([Ljava/lang/String;)V

    .line 57
    const-string v11, "\u6b64\u952e\u76d8\u4e0d\u652f\u6301\u8bed\u97f3\u8f93\u5165"

    const-string v12, "\u6b64\u9375\u76e4\u4e0d\u652f\u63f4\u8a9e\u97f3\u8f38\u5165"

    const-string v1, "No voice typing for this keyboard"

    const-string v2, "\u0644\u0627 \u062a\u062a\u0648\u0641\u0631 \u0627\u0644\u0643\u062a\u0627\u0628\u0629 \u0627\u0644\u0635\u0648\u062a\u064a\u0629 \u0644\u0647\u0630\u0647 \u0627\u0644\u0644\u0648\u062d\u0629"

    const-string v3, "Keine Spracheingabe f\u00fcr diese Tastatur"

    const-string v4, "Este teclado no tiene dictado por voz"

    const-string v5, "\u0627\u06cc\u0646 \u0635\u0641\u062d\u0647\u200c\u06a9\u0644\u06cc\u062f \u062a\u0627\u06cc\u067e \u0635\u0648\u062a\u06cc \u0646\u062f\u0627\u0631\u062f"

    const-string v6, "Keyboard ini tidak mendukung ketik suara"

    const-string v7, "Este teclado n\u00e3o tem digita\u00e7\u00e3o por voz"

    const-string v8, "\u042d\u0442\u0430 \u043a\u043b\u0430\u0432\u0438\u0430\u0442\u0443\u0440\u0430 \u043d\u0435 \u043f\u043e\u0434\u0434\u0435\u0440\u0436\u0438\u0432\u0430\u0435\u0442 \u0433\u043e\u043b\u043e\u0441\u043e\u0432\u043e\u0439 \u0432\u0432\u043e\u0434"

    const-string v9, "\u0426\u044f \u043a\u043b\u0430\u0432\u0456\u0430\u0442\u0443\u0440\u0430 \u043d\u0435 \u043f\u0456\u0434\u0442\u0440\u0438\u043c\u0443\u0454 \u0433\u043e\u043b\u043e\u0441\u043e\u0432\u0435 \u0432\u0432\u0435\u0434\u0435\u043d\u043d\u044f"

    const-string v10, "B\u00e0n ph\u00edm n\u00e0y kh\u00f4ng h\u1ed7 tr\u1ee3 nh\u1eadp b\u1eb1ng gi\u1ecdng n\u00f3i"

    filled-new-array/range {v1 .. v12}, [Ljava/lang/String;

    move-result-object v0

    invoke-static {v0}, Lcom/kashi/imebar/phrase/KashiStr;->put([Ljava/lang/String;)V

    .line 63
    const-string v11, "\u5df2\u526a\u5207\u5168\u90e8\u6587\u672c"

    const-string v12, "\u5df2\u526a\u4e0b\u5168\u90e8\u6587\u5b57"

    const-string v1, "Cut all text"

    const-string v2, "\u062a\u0645 \u0642\u0635 \u0643\u0644 \u0627\u0644\u0646\u0635"

    const-string v3, "Gesamter Text ausgeschnitten"

    const-string v4, "Se cort\u00f3 todo el texto"

    const-string v5, "\u06a9\u0644 \u0645\u062a\u0646 \u0628\u0631\u0634 \u062f\u0627\u062f\u0647 \u0634\u062f"

    const-string v6, "Semua teks dipotong"

    const-string v7, "Todo o texto recortado"

    const-string v8, "\u0412\u0435\u0441\u044c \u0442\u0435\u043a\u0441\u0442 \u0432\u044b\u0440\u0435\u0437\u0430\u043d"

    const-string v9, "\u0412\u0435\u0441\u044c \u0442\u0435\u043a\u0441\u0442 \u0432\u0438\u0440\u0456\u0437\u0430\u043d\u043e"

    const-string v10, "\u0110\u00e3 c\u1eaft to\u00e0n b\u1ed9 v\u0103n b\u1ea3n"

    filled-new-array/range {v1 .. v12}, [Ljava/lang/String;

    move-result-object v0

    invoke-static {v0}, Lcom/kashi/imebar/phrase/KashiStr;->put([Ljava/lang/String;)V

    .line 66
    const-string v11, "\u5df2\u590d\u5236\u5168\u90e8\u6587\u672c"

    const-string v12, "\u5df2\u8907\u88fd\u5168\u90e8\u6587\u5b57"

    const-string v1, "Copied all text"

    const-string v2, "\u062a\u0645 \u0646\u0633\u062e \u0643\u0644 \u0627\u0644\u0646\u0635"

    const-string v3, "Gesamter Text kopiert"

    const-string v4, "Se copi\u00f3 todo el texto"

    const-string v5, "\u06a9\u0644 \u0645\u062a\u0646 \u06a9\u067e\u06cc \u0634\u062f"

    const-string v6, "Semua teks disalin"

    const-string v7, "Todo o texto copiado"

    const-string v8, "\u0412\u0435\u0441\u044c \u0442\u0435\u043a\u0441\u0442 \u0441\u043a\u043e\u043f\u0438\u0440\u043e\u0432\u0430\u043d"

    const-string v9, "\u0412\u0435\u0441\u044c \u0442\u0435\u043a\u0441\u0442 \u0441\u043a\u043e\u043f\u0456\u0439\u043e\u0432\u0430\u043d\u043e"

    const-string v10, "\u0110\u00e3 sao ch\u00e9p to\u00e0n b\u1ed9 v\u0103n b\u1ea3n"

    filled-new-array/range {v1 .. v12}, [Ljava/lang/String;

    move-result-object v0

    invoke-static {v0}, Lcom/kashi/imebar/phrase/KashiStr;->put([Ljava/lang/String;)V

    return-void
.end method

.method private constructor <init>()V
    .locals 0

    .line 71
    invoke-direct {p0}, Ljava/lang/Object;-><init>()V

    return-void
.end method

.method static all(Ljava/lang/String;)[Ljava/lang/String;
    .locals 2

    .line 101
    sget-object v0, Lcom/kashi/imebar/phrase/KashiStr;->T:Ljava/util/Map;

    invoke-interface {v0, p0}, Ljava/util/Map;->get(Ljava/lang/Object;)Ljava/lang/Object;

    move-result-object v0

    check-cast v0, [Ljava/lang/String;

    if-eqz v0, :cond_0

    invoke-static {p0, v0}, Lio/github/leekin2/xgboard/KashiBridge;->all(Ljava/lang/String;[Ljava/lang/String;)[Ljava/lang/String;

    move-result-object v0

    return-object v0

    :cond_0
    const/4 v0, 0x1

    .line 102
    new-array v0, v0, [Ljava/lang/String;

    const/4 v1, 0x0

    aput-object p0, v0, v1

    invoke-static {p0, v0}, Lio/github/leekin2/xgboard/KashiBridge;->all(Ljava/lang/String;[Ljava/lang/String;)[Ljava/lang/String;

    move-result-object v0

    return-object v0
.end method

.method static lang(Landroid/content/Context;)I
    .locals 4

    const/4 v0, 0x0

    .line 77
    :try_start_0
    invoke-virtual {p0}, Landroid/content/Context;->getResources()Landroid/content/res/Resources;

    move-result-object p0

    invoke-virtual {p0}, Landroid/content/res/Resources;->getConfiguration()Landroid/content/res/Configuration;

    move-result-object p0

    invoke-virtual {p0}, Landroid/content/res/Configuration;->getLocales()Landroid/os/LocaleList;

    move-result-object p0

    invoke-virtual {p0, v0}, Landroid/os/LocaleList;->get(I)Ljava/util/Locale;

    move-result-object p0
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    goto :goto_0

    .line 79
    :catchall_0
    invoke-static {}, Ljava/util/Locale;->getDefault()Ljava/util/Locale;

    move-result-object p0

    .line 81
    :goto_0
    invoke-virtual {p0}, Ljava/util/Locale;->getLanguage()Ljava/lang/String;

    move-result-object v1

    .line 82
    const-string v2, "zh"

    invoke-virtual {v2, v1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v2

    const/16 v3, 0xa

    if-eqz v2, :cond_2

    .line 83
    invoke-virtual {p0}, Ljava/util/Locale;->getScript()Ljava/lang/String;

    move-result-object v0

    invoke-virtual {p0}, Ljava/util/Locale;->getCountry()Ljava/lang/String;

    move-result-object p0

    .line 84
    const-string v1, "Hant"

    invoke-virtual {v1, v0}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v0

    if-nez v0, :cond_0

    const-string v0, "TW"

    invoke-virtual {v0, p0}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v0

    if-nez v0, :cond_0

    const-string v0, "HK"

    invoke-virtual {v0, p0}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v0

    if-nez v0, :cond_0

    const-string v0, "MO"

    invoke-virtual {v0, p0}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result p0

    if-eqz p0, :cond_1

    :cond_0
    const/16 v3, 0xb

    :cond_1
    return v3

    .line 87
    :cond_2
    const-string p0, "id"

    invoke-virtual {p0, v1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result p0

    if-eqz p0, :cond_3

    const-string v1, "in"

    :cond_3
    move p0, v0

    :goto_1
    if-ge p0, v3, :cond_5

    .line 88
    sget-object v2, Lcom/kashi/imebar/phrase/KashiStr;->LANGS:[Ljava/lang/String;

    aget-object v2, v2, p0

    invoke-virtual {v2, v1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v2

    if-eqz v2, :cond_4

    return p0

    :cond_4
    add-int/lit8 p0, p0, 0x1

    goto :goto_1

    :cond_5
    return v0
.end method

.method private static varargs put([Ljava/lang/String;)V
    .locals 2

    .line 19
    sget-object v0, Lcom/kashi/imebar/phrase/KashiStr;->T:Ljava/util/Map;

    const/4 v1, 0x0

    aget-object v1, p0, v1

    invoke-interface {v0, v1, p0}, Ljava/util/Map;->put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;

    return-void
.end method

.method public static t(Landroid/content/Context;Ljava/lang/String;)Ljava/lang/String;
    .locals 1

    invoke-static {p0, p1}, Lio/github/leekin2/xgboard/KashiBridge;->tr(Landroid/content/Context;Ljava/lang/String;)Ljava/lang/String;

    move-result-object v0

    if-eqz v0, :xg_none

    return-object v0

    :xg_none

    .line 94
    sget-object v0, Lcom/kashi/imebar/phrase/KashiStr;->T:Ljava/util/Map;

    invoke-interface {v0, p1}, Ljava/util/Map;->get(Ljava/lang/Object;)Ljava/lang/Object;

    move-result-object v0

    check-cast v0, [Ljava/lang/String;

    if-eqz v0, :cond_1

    if-nez p0, :cond_0

    goto :goto_0

    .line 96
    :cond_0
    invoke-static {p0}, Lcom/kashi/imebar/phrase/KashiStr;->lang(Landroid/content/Context;)I

    move-result p0

    aget-object p0, v0, p0

    return-object p0

    :cond_1
    :goto_0
    return-object p1
.end method
