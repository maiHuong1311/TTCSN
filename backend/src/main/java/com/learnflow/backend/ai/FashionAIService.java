package com.learnflow.backend.ai;

import com.learnflow.backend.ai.dto.*;
import com.learnflow.backend.catalog.CatalogService;
import com.learnflow.backend.order.OrderService;
import com.learnflow.backend.order.dto.OrderResponse;
import java.text.NumberFormat;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.stereotype.Service;

@Service
public class FashionAIService {

  private final FashionAIProvider provider;
  private final CatalogService catalog;
  private final OrderService orders;
  private final com.learnflow.backend.store.StoreInfoService store;
  private final com.learnflow.backend.store.SizeGuideService sizes;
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
      List<com.learnflow.backend.catalog.dto.ProductResponse> candidates) {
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
    com.learnflow.backend.store.StoreInfoService store,
    com.learnflow.backend.store.SizeGuideService sizes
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

  public ChatResponse chat(Long user, ChatRequest r) {
    String normalized = AdvisorText.normalize(r.message());
    Long orderId = r.orderId();
    if (orderId == null) {
      var matcher = java.util.regex.Pattern.compile(
        "(?:don(?: hang)?|order|ma don)\\s*[#:]?\\s*(\\d+)",
        java.util.regex.Pattern.CASE_INSENSITIVE |
          java.util.regex.Pattern.UNICODE_CASE
      ).matcher(normalized);
      if (matcher.find()) try {
        orderId = Long.valueOf(matcher.group(1));
      } catch (NumberFormatException ignored) {}
    }
    if (orderId != null) {
      var order = orders.get(user, orderId, false);
      return new ChatResponse(
        "Tra cứu đơn hàng", orderSummary(order), null, List.of(), null,
        new ChatResponse.OrderLookup(order.orderId(), order.items())
      );
    }
    if (AdvisorText.orderQuestion(normalized)) return new ChatResponse(
      "Tra cứu đơn hàng", "Vui lòng nhập mã đơn hàng, ví dụ: Đơn hàng #123. Bạn chỉ có thể tra cứu đơn thuộc tài khoản của mình.",
      null, List.of()
    );
    var faq = store.answer(r.message());
    if (faq.isPresent()) return new ChatResponse(
      "Chính sách cửa hàng",
      faq.get(),
      null,
      List.of()
    );
    var messageHeight = AdvisorText.height(normalized);
    var messageWeight = AdvisorText.weight(normalized);
    var height = messageHeight == null ? r.heightCm() : messageHeight;
    var weight = messageWeight == null ? r.weightKg() : messageWeight;
    boolean detailedMeasurements = r.bustCm() != null || r.waistCm() != null ||
      r.hipCm() != null || r.shoulderCm() != null;
    boolean sizeRequest = AdvisorText.sizeQuestion(normalized) ||
      (!AdvisorText.styling(normalized) && (messageHeight != null || messageWeight != null)) ||
      (r.sizeChartCode() != null && r.productId() == null) || detailedMeasurements;
    if (sizeRequest) {
      for (int i = r.history().size() - 1; i >= 0 && (height == null || weight == null); i--) {
        var previous = r.history().get(i);
        if (previous.answer() != null) break;
        String earlier = AdvisorText.normalize(previous.question());
        if (height == null) height = AdvisorText.height(earlier);
        if (weight == null) weight = AdvisorText.weight(earlier);
      }
    }
    if (sizeRequest) {
      com.learnflow.backend.catalog.dto.ProductResponse product =
        r.productId() == null ? null : catalog.get(r.productId());
      String code =
        product == null ? r.sizeChartCode() : product.sizeChartCode();
      if (code == null && detailedMeasurements) return new ChatResponse(
        "Bảng size cửa hàng",
        "Vui lòng chọn bảng size hoặc sản phẩm đã gắn bảng size. Bạn cũng có thể nhập chiều cao/cân nặng để nhận ước lượng tham khảo.",
        null,
        List.of()
      );
      Map<String, java.math.BigDecimal> measures = new HashMap<>();
      measures.put("bustCm", r.bustCm());
      measures.put("waistCm", r.waistCm());
      measures.put("hipCm", r.hipCm());
      measures.put("shoulderCm", r.shoulderCm());
      Set<String> stock =
        product == null
          ? null
          : product
              .variants()
              .stream()
              .filter(v -> v.stockQuantity() > 0)
              .map(
                com.learnflow.backend.catalog.dto.ProductResponse.VariantResponse::size
              )
              .collect(java.util.stream.Collectors.toSet());
      if (!detailedMeasurements && (height != null || weight != null) && product != null &&
          Set.of("male", "nam", "men", "unisex").contains(Objects.toString(product.gender(), "").toLowerCase(Locale.ROOT)))
        return new ChatResponse("Tư vấn size", "Bảng ước lượng hiện dành cho thời trang nữ. Hãy chọn bảng size của sản phẩm và bổ sung số đo chi tiết để đối chiếu.", null, List.of(product));
      var advice = !detailedMeasurements && (code == null || height != null || weight != null)
        ? sizes.estimate(code, height, weight, stock)
        : sizes.advise(code, measures, stock);
      return new ChatResponse(
        "Bảng size cửa hàng",
        advice.explanation(),
        advice.size(),
        product == null ? List.of() : List.of(product),
        advice
      );
    }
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
      Map<Long, com.learnflow.backend.catalog.dto.ProductResponse> verified =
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
        } catch (com.learnflow.backend.common.web.ApiException ignored) {}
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
            .map(com.learnflow.backend.catalog.dto.ProductResponse::productName)
            .collect(java.util.stream.Collectors.joining(", ")) +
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

  private String quickAnswer(String reason, List<com.learnflow.backend.catalog.dto.ProductResponse> products) {
    if (products.isEmpty()) return reason + " Chưa tìm thấy sản phẩm còn hàng trong ngân sách hiện tại; bạn có thể thử mô tả hoặc ngân sách khác.";
    return reason + " Bạn có thể tham khảo: " + products.stream().limit(3)
      .map(com.learnflow.backend.catalog.dto.ProductResponse::productName)
      .collect(java.util.stream.Collectors.joining(", ")) +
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
