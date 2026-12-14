package com.learnflow.backend.ai;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.learnflow.backend.ai.dto.ChatRequest;
import com.learnflow.backend.catalog.CatalogService;
import com.learnflow.backend.catalog.dto.ProductResponse;
import com.learnflow.backend.order.OrderService;
import com.learnflow.backend.order.dto.OrderResponse;
import com.learnflow.backend.store.StoreInfoService;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterEach;

class FashionAIServiceTest {

  private final FashionAIProvider provider = mock(FashionAIProvider.class);
  private final CatalogService catalog = mock(CatalogService.class);
  private final OrderService orders = mock(OrderService.class);
  private final com.learnflow.backend.store.StoreInfoService store = mock(
    com.learnflow.backend.store.StoreInfoService.class
  );
  private final com.learnflow.backend.store.SizeGuideService sizes = mock(
    com.learnflow.backend.store.SizeGuideService.class
  );
  private final FashionAIService service = new FashionAIService(
    provider,
    catalog,
    orders,
    store,
    sizes
  );

  @AfterEach
  void stopWorkers() {
    service.stopAdviceExecutor();
  }

  @Test
  void estimatesSizeFromChatTextWithoutCallingGemini() throws Exception {
    var realGuide = new com.learnflow.backend.store.SizeGuideService(
      new com.fasterxml.jackson.databind.ObjectMapper());
    var advisor = new FashionAIService(provider, catalog, orders, store, realGuide);
    var result = advisor.chat(1L, GeminiFashionAIClientTest.request(
      "Tôi nặng 54kg, cao 1m65 thì mua váy size gì?", true));

    assertEquals("M", result.suggestedSize());
    assertEquals("Với chiều cao 165 cm và cân nặng 54 kg, mình gợi ý bạn thử size M. " +
      "Bạn gửi tên mẫu đang xem để mình đối chiếu bảng size của mẫu đó nhé.", result.answer());
    verifyNoInteractions(provider, orders);
  }

  @Test
  void asksForOrderCodeAndOnlyLooksUpOrdersAsTheBuyer() {
    var prompt = new ChatRequest("Đơn hàng của tôi đang ở đâu?", null, null, null);
    assertTrue(service.chat(8L, prompt).answer().contains("nhập mã"));

    when(orders.get(8L, 123L, false)).thenThrow(
      new com.learnflow.backend.common.web.ApiException(
        org.springframework.http.HttpStatus.NOT_FOUND, "Order not found"));
    var lookup = new ChatRequest("Đơn hàng #123", null, null, null);
    var missing = assertThrows(com.learnflow.backend.common.web.ApiException.class,
      () -> service.chat(8L, lookup));
    assertEquals(org.springframework.http.HttpStatus.NOT_FOUND, missing.status());
    verify(orders).get(8L, 123L, false);
    verifyNoInteractions(provider, catalog);
  }

  @Test
  void reportsOrderDetailsAndShowsSimulatedLocationOnlyWhileShipping() {
    var item = new OrderResponse.ItemResponse(1L, 2L, 3L, "Áo sơ mi", "M", "Trắng",
      2, BigDecimal.valueOf(234500), "/assets/photos/product-3.jpg", true);
    var payment = new OrderResponse.PaymentResponse(1L, "COD", "Pending",
      BigDecimal.valueOf(499000), null, null);
    var shipping = new OrderResponse(123L, 8L, "Khách hàng", "0900000000",
      "Đường Lê Duẩn, Đà Nẵng", BigDecimal.valueOf(499000), BigDecimal.valueOf(30000),
      BigDecimal.ZERO, "Shipping", null, java.time.Instant.EPOCH, List.of(item), payment);
    var delivered = new OrderResponse(124L, 8L, shipping.receiverName(), shipping.receiverPhone(),
      shipping.shippingAddress(), shipping.totalAmount(), shipping.shippingFee(), shipping.discountAmount(),
      "Delivered", null, shipping.createdAt(), shipping.items(), payment);
    when(orders.get(8L, 123L, false)).thenReturn(shipping);
    when(orders.get(8L, 124L, false)).thenReturn(delivered);
    when(store.info()).thenReturn(new StoreInfoService.Info(
      new StoreInfoService.Contact("1900 0000", null, "Nhổn, Hà Nội", null, null), List.of()));

    var lookup = service.chat(8L, new ChatRequest("123", 123L, null, null));
    var inTransit = lookup.answer();
    assertTrue(inTransit.contains("Đơn hàng #123"));
    assertTrue(inTransit.contains("Trạng thái: Đang giao hàng"));
    assertEquals(123L, lookup.orderLookup().orderId());
    assertEquals(List.of(item), lookup.orderLookup().items());
    assertFalse(inTransit.contains(item.productName()));
    assertTrue(inTransit.contains("Địa chỉ giao: Đường Lê Duẩn, Đà Nẵng"));
    assertTrue(inTransit.contains("Tổng thanh toán: 499.000"));
    assertTrue(inTransit.contains("Vị trí đơn hàng: Trạm trung chuyển trên tuyến Hà Nội → Đà Nẵng"));
    assertFalse(inTransit.contains("1900 0000"));
    assertFalse(inTransit.contains("mô phỏng"));

    var completed = service.chat(8L, new ChatRequest("124", 124L, null, null)).answer();
    assertTrue(completed.contains("Trạng thái: Đã giao hàng"));
    assertFalse(completed.contains("Vị trí đơn hàng"));
    verify(store, never()).contactText();
    verifyNoInteractions(provider, catalog);
  }

  @Test
  void ranksLocalSuggestionsUsingEarlierContextAndLatestBudget() {
    var request = new ChatRequest("Vậy dưới 300 nghìn thì sao?", null, null, null, null,
      null, null, null, null, null, null, false,
      List.of(new ChatRequest.Turn("Gợi ý đi làm dưới 500 nghìn", "Thử áo sơ mi."),
        new ChatRequest.Turn("Cao 1m60", null)));
    var result = service.chat(8L, request);
    assertTrue(result.answer().contains("đi làm"));
    verify(catalog).contextSuggestions("Vậy dưới 300 nghìn thì sao?\nGợi ý đi làm dưới 500 nghìn");
    verifyNoInteractions(provider, orders);
  }

  @Test
  void slowGeminiReturnsRankedProductsWithinFourSeconds() {
    var request = GeminiFashionAIClientTest.request("Gợi ý trang phục đi tiệc", true);
    var product = GeminiFashionAIClientTest.product(1, 2, "Active");
    when(provider.configured()).thenReturn(true);
    when(catalog.availableCatalog()).thenReturn(List.of(product));
    when(catalog.contextSuggestions(request.message(), List.of(product))).thenReturn(List.of(product));
    when(provider.advise(request, List.of(product))).thenAnswer(call -> {
      Thread.sleep(10000);
      return null;
    });
    var result = assertTimeoutPreemptively(java.time.Duration.ofSeconds(4), () -> service.chat(1L, request));
    assertEquals("Gợi ý local", result.mode());
    assertEquals(List.of(product), result.products());
    assertTrue(result.answer().contains(product.productName()));
    verify(catalog, never()).contextSuggestions(request.message());
  }

  @Test
  void selectedChartRequestsMeasurementsWithoutSizeKeyword() {
    var request = new ChatRequest(
      "Tôi cần tư vấn", null, null, null, null, "SIZE_QUAN_NU",
      null, null, null, null, null, false
    );
    var advice = new com.learnflow.backend.store.SizeGuideService.Advice(
      "SIZE_QUAN_NU", "Quần nữ", null, "Vui lòng bổ sung vòng eo, vòng ba."
    );
    when(sizes.advise(eq("SIZE_QUAN_NU"), anyMap(), isNull())).thenReturn(advice);

    var result = service.chat(1L, request);

    assertEquals(advice.explanation(), result.answer());
    verifyNoInteractions(provider, catalog);
  }

  @Test
  void displaysDirectGeminiAdviceAndKeepsOversizeAsStylingIntent() {
    var p = GeminiFashionAIClientTest.product(1, 2, "Active");
    var request = GeminiFashionAIClientTest.request(
      "Áo oversize phối thế nào?",
      true
    );
    when(provider.configured()).thenReturn(true);
    when(catalog.availableCatalog()).thenReturn(List.of(p));
    when(catalog.get(1L)).thenReturn(p);
    when(provider.advise(request, List.of(p))).thenReturn(
      new FashionAIProvider.Selection(
        List.of(1L),
        null,
        null,
        "Gemini API",
        null,
        "Phối áo rộng với quần gọn để cân bằng tỷ lệ."
      )
    );
    var result = service.chat(1L, request);
    assertEquals("Gemini API", result.mode());
    assertEquals(
      "Phối áo rộng với quần gọn để cân bằng tỷ lệ.",
      result.answer()
    );
    verifyNoInteractions(sizes);
  }

  @Test
  void generalFashionAdviceCanHaveNoProductCards() {
    var request = GeminiFashionAIClientTest.request(
      "Linen khác cotton thế nào?",
      true
    );
    when(provider.configured()).thenReturn(true);
    when(catalog.availableCatalog()).thenReturn(List.of());
    when(provider.advise(request, List.of())).thenReturn(
      new FashionAIProvider.Selection(
        List.of(),
        null,
        null,
        "Gemini API",
        null,
        "Linen thoáng mát và dễ nhăn."
      )
    );
    var result = service.chat(1L, request);
    assertEquals("Linen thoáng mát và dễ nhăn.", result.answer());
    assertTrue(result.products().isEmpty());
  }

  @Test
  void explicitOptInIsRequiredBeforeCallingTheModel() {
    var request = GeminiFashionAIClientTest.request("Tư vấn phối đồ", false);
    when(catalog.contextSuggestions(request.message())).thenReturn(List.of());
    assertEquals(
      "Gợi ý theo dữ liệu cửa hàng",
      service.chat(1L, request).mode()
    );
    verifyNoInteractions(provider);
  }

  @Test
  void questionBudgetFiltersProductsBeforeCallingGemini() {
    var expensive = GeminiFashionAIClientTest.product(1, 2, "Active");
    var request = GeminiFashionAIClientTest.request("Tư vấn áo dưới 1đ", true);
    when(provider.configured()).thenReturn(true);
    when(catalog.maximumPrice(request.message())).thenReturn(BigDecimal.ONE);
    when(catalog.availableCatalog()).thenReturn(List.of(expensive));
    when(provider.advise(request, List.of())).thenReturn(
      new FashionAIProvider.Selection(
        List.of(),
        null,
        null,
        "Gemini API",
        null,
        "Chưa có sản phẩm trong ngân sách."
      )
    );
    assertTrue(service.chat(1L, request).products().isEmpty());
    verify(provider).advise(request, List.of());
  }

  @Test
  void removesAdviceWhenStockChangesAfterTheModelRequest() {
    var p = GeminiFashionAIClientTest.product(1, 2, "Active");
    var request = GeminiFashionAIClientTest.request("Tư vấn áo", true);
    when(provider.configured()).thenReturn(true);
    when(catalog.availableCatalog()).thenReturn(List.of(p));
    when(catalog.get(1L)).thenReturn(
      GeminiFashionAIClientTest.product(1, 0, "Active")
    );
    when(provider.advise(request, List.of(p))).thenReturn(
      new FashionAIProvider.Selection(
        List.of(1L),
        null,
        null,
        "Gemini API",
        null,
        "Nội dung đã cũ, vẫn giới thiệu áo."
      )
    );
    var result = service.chat(1L, request);
    assertTrue(result.products().isEmpty());
    assertFalse(result.answer().contains("Nội dung đã cũ"));
  }

  @Test
  void providerFailureReturnsClearlyLabelledLocalSuggestions() {
    var request = GeminiFashionAIClientTest.request("Tư vấn áo", true);
    when(provider.configured()).thenReturn(true);
    when(catalog.availableCatalog()).thenReturn(List.of());
    when(provider.advise(request, List.of())).thenThrow(
      new AIProviderException("Gemini đang hết hạn mức.")
    );
    when(catalog.contextSuggestions(request.message())).thenReturn(List.of());
    var result = service.chat(1L, request);
    assertEquals("Gợi ý local", result.mode());
    assertTrue(result.answer().contains("hạn mức"));
  }

  @Test
  void rechecksQuestionBudgetIfTheProductPriceChanges() {
    var p = GeminiFashionAIClientTest.product(1, 2, "Active");
    var request = GeminiFashionAIClientTest.request(
      "Tư vấn áo dưới 500 nghìn",
      true
    );
    when(provider.configured()).thenReturn(true);
    when(catalog.maximumPrice(request.message())).thenReturn(
      new BigDecimal("500000")
    );
    when(catalog.availableCatalog()).thenReturn(List.of(p));
    var changed = new ProductResponse(
      p.productId(),
      p.categoryId(),
      p.productName(),
      p.description(),
      p.brand(),
      p.material(),
      p.gender(),
      new BigDecimal("600000"),
      null,
      p.status(),
      p.createdAt(),
      p.updatedAt(),
      p.variants(),
      p.images(),
      p.sizeChartCode()
    );
    when(catalog.get(1L)).thenReturn(changed);
    when(provider.advise(request, List.of(p))).thenReturn(
      new FashionAIProvider.Selection(
        List.of(1L),
        null,
        null,
        "Gemini API",
        null,
        "Nội dung với giá đã cũ."
      )
    );
    var result = service.chat(1L, request);
    assertTrue(result.products().isEmpty());
    assertFalse(result.answer().contains("Nội dung với giá đã cũ"));
  }

  @Test
  void fabricatedProductIdsAndSizesAreRejected() {
    var provider = mock(FashionAIProvider.class);
    var catalog = mock(CatalogService.class);
    var orders = mock(OrderService.class);
    var request = new ChatRequest(
      "A summer outfit",
      null,
      null,
      null,
      null,
      null,
      null,
      null,
      null,
      null,
      null,
      true
    );
    ProductResponse p = new ProductResponse(
      1L,
      1L,
      "Real shirt",
      "",
      "FORME",
      "Linen",
      "Unisex",
      BigDecimal.TEN,
      null,
      "Active",
      null,
      null,
      List.of(
        new ProductResponse.VariantResponse(1L, "M", "White", 1, "sku", null)
      ),
      List.of(),
      "SIZE_AO_NU"
    );
    when(catalog.availableCatalog()).thenReturn(List.of(p));
    when(catalog.get(1L)).thenReturn(p);
    when(provider.configured()).thenReturn(true);
    when(provider.advise(request, List.of(p))).thenReturn(
      new FashionAIProvider.Selection(List.of(1L, 99999L), "invented")
    );
    var result = new FashionAIService(
      provider,
      catalog,
      orders,
      mock(com.learnflow.backend.store.StoreInfoService.class),
      mock(com.learnflow.backend.store.SizeGuideService.class)
    ).chat(1L, request);
    assertEquals(1, result.products().size());
    assertEquals(1L, result.products().get(0).productId());
    assertNull(result.suggestedSize());
  }
}
