package com.learnflow.backend.ai;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.Locale;
import com.learnflow.backend.ai.dto.ChatRequest.Turn;
import java.util.regex.Pattern;

/** Local intent and unit parsing; never sends order or body measurements to a model. */
final class AdvisorText {
    private AdvisorText() {}

    static String normalize(String text) {
        return Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
            .replaceAll("\\p{M}", "").replace('đ', 'd');
    }

    static BigDecimal height(String text) {
        var compact = Pattern.compile("(?<![\\d.])([12])m(\\d{2})(?!\\d)").matcher(text);
        if (compact.find()) return new BigDecimal(compact.group(1)).multiply(BigDecimal.valueOf(100))
            .add(new BigDecimal(compact.group(2)));
        var cm = numberBefore(text, "cm");
        if (cm != null) return cm;
        var meters = numberBefore(text, "m");
        return meters == null ? null : meters.multiply(BigDecimal.valueOf(100));
    }

    static BigDecimal weight(String text) {
        return numberBefore(text, "kg|ky|can");
    }

    private static BigDecimal numberBefore(String text, String units) {
        var match = Pattern.compile("(?<![\\d.,])([0-9]+(?:[.,][0-9]+)?)\\s*(?:" + units + ")(?![\\p{L}\\d])").matcher(text);
        return match.find() ? new BigDecimal(match.group(1).replace(',', '.')) : null;
    }

    static boolean orderQuestion(String text) {
        return text.contains("don hang") || text.contains("ma don") || text.contains("order") ||
            text.contains("don cua toi");
    }

    static boolean styling(String text) {
        return text.contains("phoi") || text.contains("phong cach") || text.contains("mac gi") ||
            text.contains("trang phuc") || text.contains("outfit") || text.contains("oversize");
    }

    static boolean sizeQuestion(String text) {
        return Pattern.compile("(?<![\\p{L}])size(?![\\p{L}])").matcher(text).find() ||
            text.contains("kich co") || text.contains("chon co");
    }

    static boolean fashionTurn(Turn turn) {
        String question = normalize(turn.question());
        return turn.answer() != null && !orderQuestion(question) && !sizeQuestion(question) &&
            !question.contains("so do") && height(question) == null && weight(question) == null;
    }

    static String redactContact(String text) {
        return text.replaceAll("[\\w.+-]+@[\\w.-]+\\.[a-zA-Z]{2,}", "[email]")
            .replaceAll("(?<!\\d)(?:\\+84|0)[\\d .-]{8,13}\\d(?!\\d)", "[điện thoại]");
    }

    static String styleAdvice(String message) {
        String text = normalize(message);
        if (text.contains("oversize") || text.contains("street") || text.contains("ca tinh"))
            return "Bạn có thể phối áo oversize với quần ống đứng hoặc chân váy gọn để cân bằng tỷ lệ; thêm sneaker và một phụ kiện làm điểm nhấn.";
        if (text.contains("tiec") || text.contains("cuoi"))
            return "Bạn có thể chọn đầm đơn sắc hoặc áo kiểu phối chân váy midi, thêm giày và túi cùng tông. Tiệc ngoài trời nên ưu tiên vải thoáng và giày đế vững; khi dự cưới hãy kiểm tra dress code của chủ tiệc.";
        if (text.contains("di lam") || text.contains("cong so"))
            return "Gợi ý phối đồ đi làm: sơ mi hoặc áo kiểu cùng quần tây ống đứng, giày loafer và túi gọn. Chọn 2–3 màu trung tính như trắng, be, đen để dễ phối.";
        if (text.contains("he") || text.contains("bien"))
            return "Gợi ý cho ngày nóng: áo cotton hoặc linen phối quần thoáng hay chân váy, kết hợp sandal và phụ kiện nhẹ. Ưu tiên màu sáng và phom thoải mái.";
        if (text.contains("toi gian"))
            return "Với phong cách tối giản, thử áo trơn phối quần ống đứng hoặc chân váy đơn sắc, giữ 2–3 màu trong tổng thể và dùng một phụ kiện nhỏ làm điểm nhấn.";
        return "Bạn có thể bắt đầu với áo trơn phối quần jean hoặc chân váy, chọn hai màu chủ đạo và một phụ kiện làm điểm nhấn. Cho tôi biết phong cách, dịp mặc và ngân sách để gợi ý sát hơn.";
    }
}
