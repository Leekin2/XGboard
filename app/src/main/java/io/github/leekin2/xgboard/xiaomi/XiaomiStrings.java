package io.github.leekin2.xgboard.xiaomi;

import android.content.Context;
import android.os.LocaleList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Localized labels for the 13 extra bar actions, clipboard pin controls, and feedback toasts.
 * Supports Turkish directly plus 12 built-in locales with English fallback.
 */
public final class XiaomiStrings {
    private static final String[] LANGS = {
            "en", "ar", "de", "es", "fa", "in", "pt", "ru", "uk", "vi", "zh-CN", "zh-TW"
    };
    private static final Map<String, String[]> TABLE = new HashMap<>();
    private static final Map<String, String> TR = new HashMap<>();

    static {
        put("Emoji", "رموز تعبيرية", "Emoji", "Emoji", "ایموجی", "Emoji", "Emoji", "Эмодзи", "Емодзі", "Biểu tượng cảm xúc", "表情", "表情符號");
        put("Translate", "ترجمة", "Übersetzen", "Traducir", "ترجمه", "Terjemahkan", "Traduzir", "Перевести", "Перекласти", "Dịch", "翻译", "翻譯");
        put("Hide keyboard", "إخفاء لوحة المفاتيح", "Tastatur ausblenden", "Ocultar teclado", "پنهان کردن صفحه\u200cکلید", "Sembunyikan keyboard", "Ocultar teclado", "Скрыть клавиатуру", "Сховати клавіатуру", "Ẩn bàn phím", "收起键盘", "隱藏鍵盤");
        put("Paste", "لصق", "Einfügen", "Pegar", "جای\u200cگذاری", "Tempel", "Colar", "Вставить", "Вставити", "Dán", "粘贴", "貼上");
        put("Copy", "نسخ", "Kopieren", "Copiar", "کپی", "Salin", "Copiar", "Копировать", "Копіювати", "Sao chép", "复制", "複製");
        put("Cut", "قص", "Ausschneiden", "Cortar", "برش", "Potong", "Recortar", "Вырезать", "Вирізати", "Cắt", "剪切", "剪下");
        put("Select all", "تحديد الكل", "Alles auswählen", "Seleccionar todo", "انتخاب همه", "Pilih semua", "Selecionar tudo", "Выбрать все", "Вибрати все", "Chọn tất cả", "全选", "全選");
        put("Undo", "تراجع", "Rückgängig", "Deshacer", "واگرد", "Urungkan", "Desfazer", "Отменить", "Скасувати", "Hoàn tác", "撤销", "復原");
        put("Redo", "إعادة", "Wiederholen", "Rehacer", "ازنو", "Ulangi", "Refazer", "Повторить", "Повторити", "Làm lại", "重做", "重做");
        put("Jump to start", "الانتقال إلى البداية", "Zum Anfang", "Ir al inicio", "رفتن به ابتدا", "Lompat ke awal", "Ir para o início", "В начало", "На початок", "Về đầu", "跳到开头", "跳至開頭");
        put("Jump to end", "الانتقال إلى النهاية", "Zum Ende", "Ir al final", "رفتن به انتها", "Lompat ke akhir", "Ir para o final", "В конец", "У кінець", "Về cuối", "跳到末尾", "跳至結尾");
        put("Clear text", "مسح النص", "Text löschen", "Borrar texto", "پاک کردن متن", "Hapus teks", "Limpar texto", "Очистить текст", "Очистити текст", "Xóa văn bản", "清空文本", "清除文字");
        put("Copy / Paste", "نسخ / لصق", "Kopieren / Einfügen", "Copiar / Pegar", "کپی / جای\u200cگذاری", "Salin / Tempel", "Copiar / Colar", "Копировать / Вставить", "Копіювати / Вставити", "Sao chép / Dán", "复制 / 粘贴", "複製 / 貼上");
        put("Pin", "تثبيت", "Anheften", "Fijar", "سنجاق کردن", "Sematkan", "Fixar", "Закрепить", "Закріпити", "Ghim", "置顶", "置頂");
        put("Unpin", "إلغاء التثبيت", "Loslösen", "Desfijar", "برداشتن سنجاق", "Lepas sematan", "Desafixar", "Открепить", "Відкріпити", "Bỏ ghim", "取消置顶", "取消置頂");
        put("Settings", "الإعدادات", "Einstellungen", "Ajustes", "تنظیمات", "Setelan", "Configurações", "Настройки", "Налаштування", "Cài đặt", "设置", "設定");
        put("No voice typing for this keyboard", "لا تتوفر الكتابة الصوتية لهذه اللوحة", "Keine Spracheingabe für diese Tastatur", "Este teclado no tiene dictado por voz", "این صفحه\u200cکلید تایپ صوتی ندارد", "Keyboard ini tidak mendukung ketik suara", "Este teclado não tem digitação por voz", "Эта клавиатура не поддерживает голосовой ввод", "Ця клавіатура не підтримує голосове введення", "Bàn phím này không hỗ trợ nhập bằng giọng nói", "此键盘不支持语音输入", "此鍵盤不支援語音輸入");
        put("Cut all text", "تم قص كل النص", "Gesamter Text ausgeschnitten", "Se cortó todo el texto", "کل متن برش داده شد", "Semua teks dipotong", "Todo o texto recortado", "Весь текст вырезан", "Весь текст вирізано", "Đã cắt toàn bộ văn bản", "已剪切全部文本", "已剪下全部文字");
        put("Copied all text", "تم نسخ كل النص", "Gesamter Text kopiert", "Se copió todo el texto", "کل متن کپی شد", "Semua teks disalin", "Todo o texto copiado", "Весь текст скопирован", "Весь текст скопійовано", "Đã sao chép toàn bộ văn bản", "已复制全部文本", "已複製全部文字");
        put("Check the translation key in XGboard, Google Translate is used for now", "تحقق من مفتاح الترجمة في XGboard، يتم استخدام ترجمة Google حاليًا", "Übersetzungsschlüssel in XGboard prüfen, vorerst übersetzt Google", "Revisa la clave de traducción en XGboard, por ahora se usa el Traductor de Google", "کلید ترجمه را در XGboard بررسی کنید، فعلاً از Google Translate استفاده می‌شود", "Periksa kunci terjemahan di XGboard, sementara ini Google Terjemahan digunakan", "Verifique a chave de tradução no XGboard, por enquanto o Google Tradutor é usado", "Проверьте ключ перевода в XGboard, пока используется Google Переводчик", "Перевірте ключ перекладу в XGboard, поки що використовується Google Перекладач", "Hãy kiểm tra khóa dịch trong XGboard, tạm thời dùng Google Dịch", "请检查 XGboard 中的翻译密钥，暂时使用 Google 翻译", "請檢查 XGboard 中的翻譯金鑰，暫時使用 Google 翻譯");
        put("Translation limit reached, Google Translate is used for now", "تم بلوغ حد الترجمة، يتم استخدام ترجمة Google حاليًا", "Übersetzungslimit erreicht, vorerst übersetzt Google", "Límite de traducción alcanzado, por ahora se usa el Traductor de Google", "سقف ترجمه پر شد، فعلاً از Google Translate استفاده می‌شود", "Batas terjemahan tercapai, sementara ini Google Terjemahan digunakan", "Limite de tradução atingido, por enquanto o Google Tradutor é usado", "Лимит перевода исчерпан, пока используется Google Переводчик", "Ліміт перекладу вичерпано, поки що використовується Google Перекладач", "Đã hết lượt dịch, tạm thời dùng Google Dịch", "已达到翻译上限，暂时使用 Google 翻译", "已達翻譯上限，暫時使用 Google 翻譯");
        put("Paused", "متوقف مؤقتًا", "Pausiert", "En pausa", "متوقف\u200cشده", "Dijeda", "Pausado", "На паузе", "На паузі", "Đã tạm dừng", "已暂停", "已暫停");
        put("Pause", "إيقاف مؤقت", "Pausieren", "Pausar", "توقف موقت", "Jeda", "Pausar", "Пауза", "Пауза", "Tạm dừng", "暂停", "暫停");
        put("Resume", "استئناف", "Fortsetzen", "Reanudar", "ادامه", "Lanjutkan", "Retomar", "Продолжить", "Продовжити", "Tiếp tục", "继续", "繼續");
        put("Done", "تم", "Fertig", "Listo", "انجام شد", "Selesai", "Concluído", "Готово", "Готово", "Xong", "完成", "完成");
        put("Cancel", "إلغاء", "Abbrechen", "Cancelar", "لغو", "Batal", "Cancelar", "Отмена", "Скасувати", "Hủy", "取消", "取消");
        put("Quick actions", "إجراءات سريعة", "Schnellaktionen", "Acciones rápidas", "اقدام‌های سریع", "Aksi cepat", "Ações rápidas", "Быстрые действия", "Швидкі дії", "Tác vụ nhanh", "快捷操作", "快捷操作");
        put("Fix", "تصحيح", "Korrigieren", "Corregir", "اصلاح", "Perbaiki", "Corrigir", "Исправить", "Виправити", "Sửa lỗi", "纠错", "修正");
        put("Shorten", "اختصار", "Kürzen", "Acortar", "کوتاه کن", "Ringkas", "Encurtar", "Сократить", "Скоротити", "Rút gọn", "精简", "精簡");
        put("Formal", "رسمي", "Förmlich", "Formal", "رسمی", "Resmi", "Formal", "Деловой", "Офіційний", "Trang trọng", "正式", "正式");
        put("Casual", "ودي", "Locker", "Informal", "صمیمی", "Santai", "Informal", "Неформальный", "Невимушений", "Thân mật", "轻松", "輕鬆");
        put("Add your Gemini key", "أضف مفتاح Gemini", "Gemini-Schlüssel hinzufügen", "Añade tu clave de Gemini", "کلید Gemini خود را اضافه کنید", "Tambahkan kunci Gemini", "Adicione sua chave do Gemini", "Добавьте ключ Gemini", "Додайте ключ Gemini", "Thêm khóa Gemini", "添加 Gemini 密钥", "新增 Gemini 金鑰");
        put("Working…", "جارٍ العمل…", "Wird bearbeitet…", "Trabajando…", "در حال انجام…", "Memproses…", "Processando…", "Обработка…", "Обробка…", "Đang xử lý…", "处理中…", "處理中…");
        put("Write something first", "اكتب شيئًا أولًا", "Schreib zuerst etwas", "Escribe algo primero", "اول چیزی بنویسید", "Tulis sesuatu dulu", "Escreva algo primeiro", "Сначала напишите что-нибудь", "Спочатку напишіть щось", "Hãy viết gì đó trước", "请先输入文字", "請先輸入文字");
        put("The text is too long", "النص طويل جدًا", "Der Text ist zu lang", "El texto es demasiado largo", "متن خیلی طولانی است", "Teks terlalu panjang", "O texto é longo demais", "Текст слишком длинный", "Текст занадто довгий", "Văn bản quá dài", "文本过长", "文字過長");
        put("Does not work in this field", "لا يعمل في هذا الحقل", "Funktioniert in diesem Feld nicht", "No funciona en este campo", "در این فیلد کار نمی‌کند", "Tidak berfungsi di kolom ini", "Não funciona neste campo", "В этом поле не работает", "У цьому полі не працює", "Không hoạt động ở ô này", "此输入框不支持", "此輸入欄位不支援");
        put("Nothing to change", "لا يوجد ما يتغير", "Nichts zu ändern", "Nada que cambiar", "چیزی برای تغییر نیست", "Tidak ada yang perlu diubah", "Nada a alterar", "Нечего менять", "Нічого змінювати", "Không có gì cần đổi", "无需修改", "無需修改");
        put("No answer, try again", "لا يوجد رد، حاول مجددًا", "Keine Antwort, versuch es nochmal", "Sin respuesta, inténtalo de nuevo", "پاسخی نیامد، دوباره تلاش کنید", "Tidak ada jawaban, coba lagi", "Sem resposta, tente de novo", "Нет ответа, попробуйте ещё раз", "Немає відповіді, спробуйте ще раз", "Không có phản hồi, hãy thử lại", "未收到回复，请重试", "未收到回覆，請重試");
        put("Limit reached, try again later", "تم بلوغ الحد، حاول لاحقًا", "Limit erreicht, später nochmal", "Límite alcanzado, inténtalo luego", "سقف پر شد، کمی بعد تلاش کنید", "Batas tercapai, coba lagi nanti", "Limite atingido, tente mais tarde", "Лимит исчерпан, попробуйте позже", "Ліміт вичерпано, спробуйте пізніше", "Đã hết lượt, hãy thử lại sau", "已达上限，请稍后再试", "已達上限，請稍後再試");
        put("Check your Gemini key in XGboard", "تحقق من مفتاح Gemini في XGboard", "Prüfe deinen Gemini-Schlüssel in XGboard", "Revisa tu clave de Gemini en XGboard", "کلید Gemini خود را در XGboard بررسی کنید", "Periksa kunci Gemini di XGboard", "Verifique sua chave do Gemini no XGboard", "Проверьте ключ Gemini в XGboard", "Перевірте ключ Gemini в XGboard", "Kiểm tra khóa Gemini trong XGboard", "请检查 XGboard 中的 Gemini 密钥", "請檢查 XGboard 中的 Gemini 金鑰");
        put("The text changed, nothing was replaced", "تغيّر النص ولم يُستبدل شيء", "Text geändert, nichts ersetzt", "El texto cambió, no se reemplazó nada", "متن تغییر کرد، چیزی جایگزین نشد", "Teks berubah, tidak ada yang diganti", "O texto mudou, nada foi substituído", "Текст изменился, замена отменена", "Текст змінився, нічого не замінено", "Văn bản đã đổi, chưa thay thế", "文本已变化，未替换", "文字已變更，未替換");

        String[][] trPairs = {
                {"Emoji", "Emoji"}, {"Translate", "Çevir"}, {"Hide keyboard", "Klavyeyi gizle"},
                {"Paste", "Yapıştır"}, {"Copy", "Kopyala"}, {"Cut", "Kes"}, {"Select all", "Tümünü seç"},
                {"Undo", "Geri al"}, {"Redo", "Yinele"}, {"Jump to start", "Başa git"},
                {"Jump to end", "Sona git"}, {"Clear text", "Metni temizle"},
                {"Copy / Paste", "Kopyala / Yapıştır"}, {"Pin", "Sabitle"},
                {"Unpin", "Sabitlemeyi kaldır"}, {"Settings", "Ayarlar"},
                {"No voice typing for this keyboard", "Bu klavyede sesle yazma yok"},
                {"Cut all text", "Tüm metin kesildi"}, {"Copied all text", "Tüm metin kopyalandı"},
                {"Check the translation key in XGboard, Google Translate is used for now", "XGboard'daki çeviri anahtarını kontrol et, şimdilik Google Çeviri kullanılıyor"},
                {"Translation limit reached, Google Translate is used for now", "Çeviri sınırı doldu, şimdilik Google Çeviri kullanılıyor"},
                {"Paused", "Duraklatıldı"}, {"Pause", "Duraklat"}, {"Resume", "Devam et"},
                {"Done", "Bitti"}, {"Cancel", "İptal"},
                {"Quick actions", "Hızlı işlemler"}, {"Fix", "Düzelt"}, {"Shorten", "Kısalt"},
                {"Formal", "Resmî"}, {"Casual", "Samimi"},
                {"Add your Gemini key", "Gemini anahtarını ekle"},
                {"Working…", "Hazırlanıyor…"}, {"Write something first", "Önce bir şey yaz"},
                {"The text is too long", "Metin çok uzun"},
                {"Does not work in this field", "Bu alanda çalışmıyor"},
                {"Nothing to change", "Değişecek bir şey yok"},
                {"No answer, try again", "Yanıt gelmedi, tekrar dene"},
                {"Limit reached, try again later", "Sınır doldu, biraz sonra dene"},
                {"Check your Gemini key in XGboard", "XGboard'daki Gemini anahtarını kontrol et"},
                {"The text changed, nothing was replaced", "Metin değişti, bir şey değiştirilmedi"}
        };
        for (String[] pair : trPairs) {
            TR.put(pair[0], pair[1]);
        }
    }

    private XiaomiStrings() { }

    private static void put(String... values) {
        TABLE.put(values[0], values);
    }

    private static Locale currentLocale(Context context) {
        try {
            if (context != null) {
                LocaleList locales = context.getResources().getConfiguration().getLocales();
                if (locales != null && !locales.isEmpty()) {
                    Locale first = locales.get(0);
                    if (first != null) return first;
                }
            }
        } catch (Throwable ignored) { }
        Locale def = Locale.getDefault();
        return def != null ? def : Locale.ENGLISH;
    }

    private static int langIndex(Locale locale) {
        String lang = locale.getLanguage();
        if ("zh".equals(lang)) {
            String script = locale.getScript();
            String country = locale.getCountry();
            return ("Hant".equals(script) || "TW".equals(country) || "HK".equals(country) || "MO".equals(country))
                    ? 11 : 10;
        }
        if ("id".equals(lang)) {
            lang = "in";
        }
        for (int i = 0; i < 10; i++) {
            if (LANGS[i].equals(lang)) {
                return i;
            }
        }
        return 0;
    }

    /** Returns the localized string for {@code english} using the context's active locale. */
    public static String t(Context context, String english) {
        if (english == null) return "";
        Locale locale = currentLocale(context);
        if ("tr".equals(locale.getLanguage())) {
            String tr = TR.get(english);
            if (tr != null) return tr;
        }
        String[] row = TABLE.get(english);
        return row == null ? english : row[langIndex(locale)];
    }

    /** Returns every known translation of {@code english} (for deduplicating function lists). */
    public static String[] allSpellings(String english) {
        if (english == null) return new String[0];
        String[] row = TABLE.get(english);
        String[] base = row != null ? row : new String[]{english};
        String tr = TR.get(english);
        if (tr == null) return Arrays.copyOf(base, base.length);
        for (String s : base) {
            if (tr.equals(s)) return Arrays.copyOf(base, base.length);
        }
        String[] out = Arrays.copyOf(base, base.length + 1);
        out[base.length] = tr;
        return out;
    }
}
