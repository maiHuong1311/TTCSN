package com.learnflow.backend.ai;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.Locale;
import com.learnflow.backend.ai.dto.ChatContext.Intent;
import com.learnflow.backend.ai.dto.ChatContext.Measurements;
import com.learnflow.backend.ai.dto.ChatRequest.Turn;
import java.util.regex.Pattern;

/** Local intent and unit parsing; never sends order or body measurements to a model. */
final class AdvisorText {
    private AdvisorText() {}

    static String normalize(String text) {
        return Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
            .replaceAll("\\p{M}", "").replace('đ', 'd');
    }

    private static final String NUMBER = "([0-9]+(?:[.,][0-9]+)?)";
    private static final String MEASUREMENT_LABEL = "(?:vong (?:nguc|eo|ba|mong|hong)|nguc|eo|mong|hong|vai|bust|waist|hips?|shoulders?)";
    private static final String PRODUCT_LEAD =
        "^(?:(?:toi|minh|em|ban) +)?(?:(?:muon|can|hay|cho minh|cho toi) +)?"
        + "(?:(?:duoc +)?tu van(?: +(?:ve|cho))?|tim(?: +kiem)?|xem|quan tam(?: +den)?|chon|lay)"
        + "(?: +(?:giup minh|giup toi))?(?: +|$)";

    static String words(String text) {
        return normalize(text).replaceAll("[^a-z0-9]+", " ").strip();
    }

    static String productQuery(String text) {
        return words(text).replaceFirst(PRODUCT_LEAD, "")
            .replaceFirst("^(?:size|kich co|chat lieu|mau sac)(?: +(?:cua|cho))? +", "")
            .replaceFirst("^(?:(?:san pham|ten mau|mau|chiec|cai|doi) +)+", "")
            .replaceFirst(" +(?:duoc khong|voi a|nhe|a)$", "").strip();
    }

    static boolean productRequest(String text) {
        return words(text).matches(".*\\b(?:san pham|ten mau|mau nay|mau do|mon nay|mon do|quan tam den)\\b.*")
            || words(text).matches("^(?:(?:toi|minh|em) +)?(?:(?:muon|can) +)?(?:chon|lay) +.+")
            || words(text).matches(".*\\btu van (?:ve|cho) (?:ao|dam|vay|quan|tui|giay) +.+");
    }

    static boolean searchQuestion(String text) {
        return words(text).matches("^(?:(?:toi|minh|em|ban) +)?(?:(?:dang|muon|can|hay|giup toi) +)?(?:tim(?: +kiem)?|xem) +.+");
    }

    static Intent explicitIntent(String text) {
        String query = words(text);
        if (searchQuestion(query)) return Intent.SEARCH;
        if (query.matches(".*\\b(?:goi y (?:trang phuc|thoi trang|outfit|bo do)|mac gi|nen mac gi|trang phuc (?:di|cho|du))\\b.*"))
            return Intent.OUTFIT;
        if (query.matches(".*\\b(?:chat lieu|thanh phan vai|vai gi|vai loai nao|material)\\b.*"))
            return Intent.MATERIAL;
        if (query.matches(".*\\b(?:mau sac|mau gi|mau nao|may mau|nhung mau|colors?)\\b.*")
            || query.matches("^(?:tu van |con |co )?mau$")) return Intent.COLOR;
        if (sizeQuestion(query) || query.contains("so do")) return Intent.SIZE;
        if (query.matches(".*\\b(?:phoi do|phoi the nao|phoi voi|cach phoi|phoi sao|mix and match)\\b.*"))
            return Intent.STYLING;
        return null;
    }

    static Measurements readMeasurements(String text) {
        return new Measurements(
            valid(height(text), 50, 250),
            valid(weight(text), 20, 350),
            valid(labeled(text, "vong nguc|nguc|bust"), 30, 200),
            valid(labeled(text, "vong eo|eo|waist"), 30, 200),
            valid(labeled(text, "vong ba|vong mong|vong hong|mong|hong|hips?"), 30, 220),
            valid(labeled(text, "rong vai|vai|shoulders?"), 20, 80)
        );
    }

    static boolean hasBodyMeasurements(Measurements m) {
        return m.bustCm() != null || m.waistCm() != null || m.hipCm() != null || m.shoulderCm() != null;
    }

    static Measurements merge(Measurements latest, Measurements earlier) {
        return new Measurements(first(latest.heightCm(), earlier.heightCm()),
            first(latest.weightKg(), earlier.weightKg()), first(latest.bustCm(), earlier.bustCm()),
            first(latest.waistCm(), earlier.waistCm()), first(latest.hipCm(), earlier.hipCm()),
            first(latest.shoulderCm(), earlier.shoulderCm()));
    }

    private static BigDecimal first(BigDecimal latest, BigDecimal earlier) {
        return latest == null ? earlier : latest;
    }

    private static BigDecimal valid(BigDecimal value, int min, int max) {
        return value != null && value.compareTo(BigDecimal.valueOf(min)) >= 0
            && value.compareTo(BigDecimal.valueOf(max)) <= 0 ? value : null;
    }

    private static BigDecimal labeled(String text, String label) {
        var match = Pattern.compile("\\b(?:" + label + ")\\b\\s*(?:(?:la|do|khoang)\\s+|[:=]\\s*)?"
            + NUMBER + "(?![\\d]|[.,]\\d)").matcher(text);
        return match.find() ? decimal(match.group(1)) : null;
    }

    private static BigDecimal decimal(String value) {
        return new BigDecimal(value.replace(',', '.'));
    }

    static BigDecimal height(String text) {
        var compact = Pattern.compile("(?<![\\d.])([12])m(\\d{2})(?!\\d)").matcher(text);
        if (compact.find()) return new BigDecimal(compact.group(1)).multiply(BigDecimal.valueOf(100))
            .add(new BigDecimal(compact.group(2)));
        var centimeters = text.replaceAll("\\b" + MEASUREMENT_LABEL
            + "\\b\\s*(?:(?:la|do|khoang)\\s+|[:=]\\s*)?" + NUMBER + "\\s*(?:cm)?", "");
        var meters = numberBefore(centimeters, "m");
        if (meters != null) return meters.multiply(BigDecimal.valueOf(100));
        var explicitlyLabeled = labeled(centimeters, "chieu cao|cao");
        return explicitlyLabeled == null ? numberBefore(centimeters, "cm") : explicitlyLabeled;
    }

    static BigDecimal weight(String text) {
        var weight = numberBefore(text, "kg|ky|can");
        return weight == null ? labeled(text, "can nang|nang") : weight;
    }

    private static BigDecimal numberBefore(String text, String units) {
        var match = Pattern.compile("(?<![\\d.,])([0-9]+(?:[.,][0-9]+)?)\\s*(?:" + units + ")(?![\\p{L}\\d])").matcher(text);
        return match.find() ? new BigDecimal(match.group(1).replace(',', '.')) : null;
    }

    static boolean orderQuestion(String text) {
        return words(text).matches(".*\\b(?:don hang|ma don|order|don cua toi|don cua minh)\\b.*");
    }

    static boolean styling(String text) {
        return text.contains("phoi") || text.contains("phong cach") || text.contains("mac gi") ||
            text.contains("trang phuc") || text.contains("outfit") || text.contains("oversize");
    }

    static boolean sizeQuestion(String text) {
        return Pattern.compile("(?<![\\p{L}])size(?![\\p{L}])").matcher(text).find() ||
            text.contains("kich co") || text.contains("chon co");
    }

    static boolean measurementText(String text) {
        return height(text) != null || weight(text) != null || labeled(text, MEASUREMENT_LABEL) != null;
    }

    static boolean fashionTurn(Turn turn) {
        String question = normalize(turn.question());
        return turn.answer() != null && !orderQuestion(question) && !sizeQuestion(question) &&
            !question.contains("so do") && !measurementText(question);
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
