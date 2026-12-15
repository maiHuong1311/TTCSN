package com.learnflow.backend.ai;

import com.learnflow.backend.ai.dto.*;
import com.learnflow.backend.ai.dto.ChatContext.*;
import com.learnflow.backend.catalog.CatalogService;
import com.learnflow.backend.catalog.dto.ProductResponse;
import com.learnflow.backend.common.web.ApiException;
import com.learnflow.backend.order.OrderService;
import com.learnflow.backend.order.dto.OrderResponse;
import com.learnflow.backend.store.SizeGuideService;
import com.learnflow.backend.store.StoreInfoService;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class FashionAIService {

  private final FashionAIProvider provider;
  private final CatalogService catalog;
  private final OrderService orders;
  private final StoreInfoService store;
  private final SizeGuideService sizes;
  private final ThreadPoolExecutor adviceExecutor = new ThreadPoolExecutor(
    0, 4, 30, TimeUnit.SECONDS, new SynchronousQueue<>(), task -> {
      Thread thread = new Thread(task, "fashion-advice");
      thread.setDaemon(true);
      return thread;
    }
  );

  @jakarta.annotation.PreDestroy
  void stopAdviceExecutor() {
    adviceExecutor.shutdownNow();
  }

  private FashionAIProvider.Selection adviseQuickly(ChatRequest request,
      List<ProductResponse> candidates) {
    Future<FashionAIProvider.Selection> task;
    try {
      task = adviceExecutor.submit(() -> provider.advise(request, candidates));
    } catch (RejectedExecutionException ex) {
      throw new AIProviderException("Trợ lý đang bận. Đây là gợi ý nhanh theo danh mục cửa hàng.");
    }
    try {
      return task.get(2800, TimeUnit.MILLISECONDS);
    } catch (TimeoutException ex) {
      task.cancel(true);
      throw new AIProviderException("Để bạn không phải chờ, đây là gợi ý nhanh theo danh mục cửa hàng.");
    } catch (InterruptedException ex) {
      task.cancel(true);
      Thread.currentThread().interrupt();
      throw new AIProviderException("Đây là gợi ý nhanh theo danh mục cửa hàng.");
    } catch (ExecutionException ex) {
      if (ex.getCause() instanceof AIProviderException cause) throw cause;
      throw new AIProviderException("Trợ lý hiện chưa thể phản hồi. Đây là gợi ý nhanh theo danh mục cửa hàng.", ex.getCause());
    }
  }

  public FashionAIService(
    FashionAIProvider p,
    CatalogService c,
    OrderService o,
    StoreInfoService store,
    SizeGuideService sizes
  ) {
    provider = p;
    catalog = c;
    orders = o;
    this.store = store;
    this.sizes = sizes;
  }

  public AiStatusResponse status() {
    return provider.status();
  }

  private static final Pattern ORDER_CODE = Pattern.compile(
    "\\b(?:ma don(?: hang)?|don(?: hang)?|order)\\s*[#:]?\\s*(\\d+)\\b");
  private static final Set<Intent> PRODUCT_TOPICS = Set.of(Intent.PRODUCT, Intent.SEARCH, Intent.SIZE,
    Intent.MATERIAL, Intent.COLOR, Intent.STYLING);

  public ChatResponse chat(Long user, ChatRequest r) {
    String text = AdvisorText.normalize(r.message());
    ChatContext previous = r.context() == null
      ? new ChatContext(Intent.OUTFIT, Stage.ANSWERED, null, null, null, null, null)
      : r.context();
    var written = AdvisorText.readMeasurements(text);
    var supplied = AdvisorText.merge(written, new Measurements(
      r.heightCm(), r.weightKg(), r.bustCm(), r.waistCm(), r.hipCm(), r.shoulderCm()));
    var measurements = AdvisorText.merge(supplied, previous.measurements());
    Long orderId = orderId(r, text, previous.stage());
    boolean asksPolicy = AdvisorText.words(text).matches(
      ".*\\b(?:chinh sach|doi tra|tra hang|doi hang|hoan hang)\\b.*");
    if (r.orderId() != null || (!asksPolicy && (orderId != null || AdvisorText.orderQuestion(text)))) {
      return orderReply(user, orderId).withContext(state(previous, Intent.ORDER,
        orderId == null ? Stage.ASK_ORDER_ID : Stage.ANSWERED, null, null, measurements, List.of()));
    }

    var faq = store.answer(r.message());
    if (faq.isPresent() || AdvisorText.words(text).matches(".*\\bchinh sach (?:mua hang|cua hang)\\b.*")) {
      return new ChatResponse("Chính sách cửa hàng", faq.orElse(
        "Bạn muốn tìm hiểu quy trình mua hàng, giao hàng, thanh toán hay đổi trả? Bạn có thể xem chi tiết ở trang Chính sách."),
        null, List.of()).withContext(state(previous, Intent.POLICY, Stage.ANSWERED,
          null, null, measurements, List.of()));
    }

    if (r.sizeChartCode() != null && r.productId() == null && r.context() == null
        && !AdvisorText.productRequest(text)) {
      var topic = AdvisorText.explicitIntent(text);
      if (topic == null || topic == Intent.SIZE) return sizeReply(previous, null, r.sizeChartCode(), measurements);
    }

    boolean waitingForProduct = previous.stage() == Stage.SELECT_PRODUCT || previous.stage() == Stage.CONFIRM_PRODUCT;
    var names = catalog.activeProductNames();
    List<Long> matches = AdvisorProductMatch.exact(text, names);
    String intentText = AdvisorText.words(text);
    if (!matches.isEmpty()) {
      for (var name : names) {
        if (matches.contains(name.id())) intentText = intentText.replace(AdvisorText.words(name.name()), " ");
      }
    }
    Intent explicit = AdvisorText.explicitIntent(intentText);
    // A search request with its full target removed still starts with a search verb.
    if (explicit == null && AdvisorText.searchQuestion(text)) explicit = Intent.SEARCH;

    boolean measurementMessage = AdvisorText.measurementText(text);
    if (explicit == null && (measurementMessage || AdvisorText.hasBodyMeasurements(supplied))) explicit = Intent.SIZE;
    if (explicit == null && r.sizeChartCode() != null) explicit = Intent.SIZE;
    if (explicit == Intent.OUTFIT || (explicit == Intent.STYLING && matches.isEmpty()
        && (previous.productId() == null || looksLikeNewStylingTopic(intentText))
        && !AdvisorText.productRequest(intentText))) {
      return suggest(r, previous, explicit, measurements, measurementMessage);
    }

    Long chosen = r.productId();
    if (chosen == null && explicit == null && waitingForProduct) {
      chosen = AdvisorProductMatch.choice(text, previous.stage() == Stage.CONFIRM_PRODUCT
        ? previous.choiceProductIds() : previous.suggestedProductIds());
    }
    if (chosen != null) matches = List.of(chosen);

    boolean asksForNamedProduct = AdvisorText.productRequest(text) && !refersToSelection(intentText);
    boolean looksLikeName = AdvisorText.productQuery(intentText)
      .matches("^(?:ao|quan|chan vay|dam|vay|tui|giay|that lung)(?: +[a-z0-9]+){2,}$")
      && !r.message().strip().matches("(?isu)^vậy\\b.*")
      && !AdvisorText.styling(intentText) && catalog.maximumPrice(r.message()) == null;
    boolean pendingName = waitingForProduct && explicit == null && !refersToSelection(intentText);
    boolean productLookup = chosen != null || !matches.isEmpty() || pendingName || asksForNamedProduct
      || explicit == Intent.SEARCH || looksLikeName;
    if (productLookup && matches.isEmpty()) {
      matches = AdvisorProductMatch.byQuery(text, names);
    }

    Intent intent = explicit;
    if (intent == null && productLookup) {
      intent = waitingForProduct ? previous.intent() : Intent.PRODUCT;
    }
    if (intent == null && previous.productId() != null && PRODUCT_TOPICS.contains(previous.intent())) {
      intent = previous.intent();
    }
    if (intent == null && previous.intent() == Intent.SIZE && previous.stage() == Stage.ASK_MEASUREMENTS) {
      intent = Intent.SIZE;
    }
    if (intent == null) return suggest(r, previous,
      previous.intent() == Intent.STYLING ? Intent.STYLING : Intent.OUTFIT, measurements, measurementMessage);

    if (matches.size() > 1) {
      var products = matches.stream().map(this::activeProduct).filter(Objects::nonNull).toList();
      if (products.size() > 1) return new ChatResponse("Xác nhận sản phẩm",
        "Mình tìm thấy nhiều mẫu có tên phù hợp. Bạn chọn đúng mẫu bên dưới hoặc nhập số thứ tự của mẫu nhé.",
        null, products).withContext(state(previous, intent, Stage.CONFIRM_PRODUCT,
          null, null, measurements, ids(products)));
      matches = ids(products);
    }

    ProductResponse product = productLookup
      ? (matches.isEmpty() ? null : activeProduct(matches.get(0)))
      : activeProduct(previous.productId());
    if (productLookup && product == null) return new ChatResponse("Tìm sản phẩm",
      "Hiện tại mình chưa tìm thấy sản phẩm bạn yêu cầu. Bạn có thể kiểm tra lại tên hoặc gửi tên đầy đủ nhé.",
      null, List.of()).withContext(state(previous, intent, Stage.SELECT_PRODUCT,
        null, null, measurements, List.of()));

    if (intent == Intent.SIZE) {
      String chart = product != null ? product.sizeChartCode()
        : r.sizeChartCode() != null ? r.sizeChartCode() : previous.sizeChartCode();
      return sizeReply(previous, product, chart, measurements);
    }

    if (product == null) {
      return new ChatResponse(mode(intent), "Bạn cho mình biết tên mẫu muốn tư vấn nhé.", null, List.of())
        .withContext(state(previous, intent, Stage.SELECT_PRODUCT, null, null, measurements, List.of()));
    }

    String answer = switch (intent) {
      case MATERIAL -> product.material() == null || product.material().isBlank()
        ? "Cửa hàng chưa công bố chất liệu của " + product.productName() + ". Bạn có thể liên hệ FORME để hỏi thêm."
        : "Chất liệu của " + product.productName() + " theo danh mục cửa hàng là " + product.material() + ".";
      case COLOR -> colorAnswer(product);
      case STYLING -> stylingAnswer(product);
      default -> "Đây là sản phẩm " + product.productName()
        + " mà bạn đang quan tâm. Bạn muốn được tư vấn về kích cỡ, chất liệu, màu sắc hay cách phối đồ?";
    };
    Stage stage = intent == Intent.PRODUCT || intent == Intent.SEARCH ? Stage.ASK_PURPOSE : Stage.ANSWERED;
    return new ChatResponse(mode(intent), answer, null, List.of(product))
      .withContext(state(previous, intent, stage, product.productId(), null, measurements, List.of()));
  }

  private static boolean looksLikeNewStylingTopic(String text) {
    return !refersToSelection(text) && AdvisorText.words(text)
      .matches(".*\\b(?:ao|dam|vay|quan|di lam|du tiec|di bien|di choi)\\b.*");
  }

  private static boolean refersToSelection(String text) {
    return AdvisorText.words(text).matches(".*\\b(?:(?:san pham|mau|mon|ao|dam|quan|vay) (?:nay|do|vua chon)|cai nay)\\b.*");
  }

  private ChatResponse suggest(ChatRequest r, ChatContext previous, Intent intent,
      Measurements measurements, boolean measurementMessage) {
    // In an established conversation keep only the active styling thread in the prompt.
    boolean continuing = r.context() == null || previous.intent() == intent;
    List<ChatRequest.Turn> history = continuing
      ? r.history().stream().filter(AdvisorText::fashionTurn).toList() : List.of();
    var request = new ChatRequest(r.message(), null, null, null, null, null,
      null, null, null, null, null, r.allowExternalAi() && !measurementMessage, history);
    var reply = suggestions(request);
    return reply.withContext(new ChatContext(intent, Stage.ANSWERED, null, null,
      measurements, ids(reply.products()), List.of()));
  }

  private ChatResponse sizeReply(ChatContext previous, ProductResponse product, String chart,
      Measurements m) {
    var measures = new HashMap<String, BigDecimal>();
    measures.put("bustCm", m.bustCm());
    measures.put("waistCm", m.waistCm());
    measures.put("hipCm", m.hipCm());
    measures.put("shoulderCm", m.shoulderCm());
    var products = product == null ? List.<ProductResponse>of() : List.of(product);
    Set<String> stock = product == null ? null : product.variants().stream()
      .filter(v -> v.stockQuantity() > 0).map(ProductResponse.VariantResponse::size)
      .collect(Collectors.toSet());

    SizeGuideService.Advice advice;
    Stage stage;
    if (product != null || chart != null) {
      advice = sizes.advise(chart, measures, stock);
      boolean missing = chart != null && sizes.find(chart)
        .map(c -> c.measurements().stream().anyMatch(key -> measures.get(key) == null)).orElse(false);
      stage = missing ? Stage.ASK_MEASUREMENTS : Stage.ANSWERED;
    } else if (AdvisorText.hasBodyMeasurements(m) || previous.stage() == Stage.CONFIRM_PRODUCT) {
      advice = new SizeGuideService.Advice(null, null, null,
        "Bạn gửi tên mẫu muốn thử để mình đối chiếu các số đo với bảng size của mẫu nhé.");
      stage = Stage.SELECT_PRODUCT;
    } else {
      advice = sizes.estimate(null, m.heightCm(), m.weightKg(), null);
      stage = m.heightCm() != null && m.weightKg() != null ? Stage.SELECT_PRODUCT : Stage.ASK_MEASUREMENTS;
    }
    String answer = product == null ? advice.explanation() : product.productName() + "\n" + advice.explanation();
    return new ChatResponse("Bảng size cửa hàng", answer, advice.size(), products, advice)
      .withContext(state(previous, Intent.SIZE, stage, product == null ? null : product.productId(),
        chart, m, List.of()));
  }

  private ProductResponse activeProduct(Long id) {
    if (id == null) return null;
    try {
      return catalog.get(id);
    } catch (ApiException ex) {
      if (ex.status() != HttpStatus.NOT_FOUND) throw ex;
      return null;
    }
  }

  private String colorAnswer(ProductResponse product) {
    var colors = product.variants().stream().map(ProductResponse.VariantResponse::color)
      .filter(Objects::nonNull).filter(color -> !color.isBlank()).distinct().toList();
    return colors.isEmpty() ? "Cửa hàng chưa công bố màu của " + product.productName() + "."
      : product.productName() + " có các màu trong danh mục: " + String.join(", ", colors)
        + ". Bạn có thể mở trang sản phẩm để kiểm tra từng màu và size còn hàng.";
  }

  private String stylingAnswer(ProductResponse product) {
    String name = AdvisorText.words(product.productName());
    String idea = name.matches("^(dam|vay lien) .*")
      ? "thử phối cùng giày và túi đồng tông để giữ điểm nhấn ở chiếc đầm"
      : name.matches("^(quan|chan vay) .*")
        ? "thử phối cùng áo trơn và giày đơn giản để cân bằng tổng thể"
        : "thử phối cùng các món trơn màu trung tính để mẫu này làm điểm nhấn";
    return "Với " + product.productName() + ", bạn có thể " + idea + ". Bạn định mặc trong dịp nào?";
  }

  private static String mode(Intent intent) {
    return switch (intent) {
      case SIZE -> "Tư vấn size";
      case MATERIAL -> "Tư vấn chất liệu";
      case COLOR -> "Tư vấn màu sắc";
      case STYLING -> "Gợi ý phối đồ";
      case SEARCH -> "Tìm sản phẩm";
      default -> "Tư vấn sản phẩm";
    };
  }

  private static List<Long> ids(List<ProductResponse> products) {
    return products.stream().map(ProductResponse::productId).limit(8).toList();
  }

  private static ChatContext state(ChatContext previous, Intent intent, Stage stage,
      Long productId, String chart, Measurements measurements, List<Long> choices) {
    return new ChatContext(intent, stage, productId, chart, measurements, previous.suggestedProductIds(), choices);
  }

  private Long orderId(ChatRequest r, String text, Stage stage) {
    if (r.orderId() != null) return r.orderId();
    var match = ORDER_CODE.matcher(text);
    String value = match.find() ? match.group(1) : null;
    if (value == null && stage == Stage.ASK_ORDER_ID && text.strip().matches("#?\\d+"))
      value = text.strip().replace("#", "");
    try {
      Long id = value == null ? null : Long.valueOf(value);
      return id != null && id > 0 ? id : null;
    } catch (NumberFormatException ignored) {
      return null;
    }
  }

  private ChatResponse orderReply(Long user, Long orderId) {
    if (orderId == null) return new ChatResponse("Tra cứu đơn hàng",
      "Vui lòng nhập mã đơn hàng, ví dụ: Đơn hàng #123. Bạn chỉ có thể tra cứu đơn thuộc tài khoản của mình.",
      null, List.of());
    var order = orders.get(user, orderId, false);
    return new ChatResponse("Tra cứu đơn hàng", orderSummary(order), null, List.of(), null,
      new ChatResponse.OrderLookup(order.orderId(), order.items()), null);
  }

  private ChatResponse suggestions(ChatRequest r) {
    // Keep the latest budget first for the catalog parser.
    var query = new StringBuilder(r.message());
    for (int i = r.history().size() - 1; i >= 0; i--) {
      var earlier = r.history().get(i);
      if (AdvisorText.fashionTurn(earlier)) query.append("\n").append(earlier.question());
    }
    String catalogQuery = query.toString();
    if (!r.allowExternalAi() || !provider.configured()) {
      var suggestions = catalog.contextSuggestions(catalogQuery);
      return new ChatResponse("Gợi ý theo dữ liệu cửa hàng",
        AdvisorText.styleAdvice(catalogQuery) + " " + quickAnswer("", suggestions).strip(),
        null, suggestions);
    }
    var maximum = catalog.maximumPrice(catalogQuery);
    var candidates = catalog
      .availableCatalog()
      .stream()
      .filter(
        p ->
          maximum == null ||
          (p.salePrice() == null ? p.price() : p.salePrice()).compareTo(
            maximum
          ) <= 0
      )
      .toList();
    var quickSuggestions = catalog.contextSuggestions(catalogQuery, candidates);
    try {
      var result = adviseQuickly(r, candidates);
      if (result == null) throw new IllegalStateException();
      Map<Long, ProductResponse> verified =
        new LinkedHashMap<>();
      for (Long id : result.productIds() == null
        ? List.<Long>of()
        : result.productIds()) {
        if (
          id == null ||
          candidates.stream().noneMatch(p -> p.productId().equals(id))
        ) continue;
        try {
          var p = catalog.get(id);
          if (!"Active".equals(p.status())) continue;
          if (
            p
              .variants()
              .stream()
              .noneMatch(v -> v.stockQuantity() > 0)
          ) continue;
          var effectivePrice =
            p.salePrice() == null ? p.price() : p.salePrice();
          if (
            (maximum != null && effectivePrice.compareTo(maximum) > 0) ||
            (result.maxPrice() != null &&
              effectivePrice.compareTo(result.maxPrice()) > 0)
          ) continue;
          verified.put(id, p);
        } catch (ApiException ignored) {}
        if (verified.size() >= 8) break;
      }
      var products = List.copyOf(verified.values());
      boolean allProductsVerified =
        result.productIds() != null &&
        new HashSet<>(result.productIds()).equals(verified.keySet());
      String context = switch (Objects.toString(result.occasion(), "")) {
        case "work" -> "đi làm";
        case "wedding" -> "dự tiệc cưới";
        case "summer" -> "mùa hè";
        case "casual" -> "đi chơi hằng ngày";
        default -> "nhu cầu của bạn";
      };
      String answer = products.isEmpty()
        ? "Chưa tìm thấy sản phẩm còn hàng đáp ứng yêu cầu trong danh mục hiện tại. Bạn có thể đổi ngân sách hoặc mô tả phong cách khác."
        : "Gợi ý cho " +
          context +
          ": " +
          products
            .stream()
            .map(ProductResponse::productName)
            .collect(Collectors.joining(", ")) +
          ". Giá và tồn kho đã được đối chiếu với cửa hàng. Bạn có thể chọn sản phẩm để xem màu, size và tư vấn số đo.";
      if (
        "Gemini API".equals(result.mode()) &&
        result.answer() != null &&
        !result.answer().isBlank() &&
        allProductsVerified
      ) answer = result.answer();
      return new ChatResponse(
        Set.of("Gemini API", "Gemini + RAG").contains(
          Objects.toString(result.mode(), "")
        )
          ? result.mode()
          : "Gợi ý local",
        answer,
        null,
        products
      );
    } catch (AIProviderException ex) {
      return new ChatResponse(
        "Gợi ý local",
        AdvisorText.styleAdvice(catalogQuery) + " " + quickAnswer(ex.getMessage(), quickSuggestions),
        null,
        quickSuggestions
      );
    } catch (Exception ex) {
      return new ChatResponse(
        "Gợi ý local",
        AdvisorText.styleAdvice(catalogQuery) + " " + quickAnswer("Đây là gợi ý nhanh theo danh mục cửa hàng.", quickSuggestions),
        null,
        quickSuggestions
      );
    }
  }

  private String quickAnswer(String reason, List<ProductResponse> products) {
    if (products.isEmpty()) return reason + " Chưa tìm thấy sản phẩm còn hàng trong ngân sách hiện tại; bạn có thể thử mô tả hoặc ngân sách khác.";
    return reason + " Bạn có thể tham khảo: " + products.stream().limit(3)
      .map(ProductResponse::productName)
      .collect(Collectors.joining(", ")) +
      ". Xem giá, màu và kích cỡ còn hàng trên các thẻ sản phẩm bên dưới.";
  }

  private String orderSummary(OrderResponse order) {
    var currency = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("vi-VN"));
    var answer = new StringBuilder("Đơn hàng #").append(order.orderId())
      .append("\nTrạng thái: ").append(statusLabel(order.orderStatus()))
      .append("\nĐịa chỉ giao: ").append(order.shippingAddress())
      .append("\nTổng thanh toán: ").append(currency.format(order.totalAmount()))
      .append("\nThanh toán: ")
      .append(order.payment() == null ? "Chưa có thông tin" : statusLabel(order.payment().paymentStatus()));
    if ("Shipping".equals(order.orderStatus())) {
      answer.append("\nVị trí đơn hàng: ").append(simulatedStation(order.shippingAddress()));
    }
    return answer.toString();
  }

  private String simulatedStation(String shippingAddress) {
    String storeAddress = store.info().contact().address();
    String origin = storeAddress.substring(storeAddress.lastIndexOf(',') + 1).strip();
    String destination = shippingAddress.substring(shippingAddress.lastIndexOf(',') + 1).strip();
    String destinationName = destination.replaceFirst("(?iu)^(?:thành phố|tỉnh|tp\\.?)\\s+", "");
    if (origin.equalsIgnoreCase(destinationName)) {
      return "Trạm phân loại nội thành " + origin;
    }
    return "Trạm trung chuyển trên tuyến " + origin + " → " + destination;
  }

  private String statusLabel(String value) {
    return switch (value) {
      case "Pending" -> "Chờ xác nhận";
      case "Confirmed" -> "Đã xác nhận";
      case "Shipping" -> "Đang giao hàng";
      case "Delivered" -> "Đã giao hàng";
      case "Cancelled" -> "Đã hủy";
      case "Paid" -> "Đã thanh toán";
      case "Failed" -> "Không thành công";
      case "Refunded" -> "Đã ghi nhận hoàn tiền";
      default -> value;
    };
  }
}
