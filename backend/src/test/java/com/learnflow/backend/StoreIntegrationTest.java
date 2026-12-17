package com.learnflow.backend;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.*;
import com.learnflow.backend.auth.AuthService;
import com.learnflow.backend.auth.RegistrationMailService;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@Transactional
class StoreIntegrationTest extends AbstractIntegrationTest {

    @Test
    void onlyAdminCanUploadAndReturnedPhotoIsPubliclyReadable() throws Exception {
        var bytes = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(3, 4, java.awt.image.BufferedImage.TYPE_INT_RGB), "png", bytes);
        var file = new org.springframework.mock.web.MockMultipartFile("file", "photo.png", "image/png", bytes.toByteArray());
        mvc.perform(multipart("/api/admin/product-images").file(file)).andExpect(status().isUnauthorized());
        mvc.perform(multipart("/api/admin/product-images").file(file).header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
        var result = mvc.perform(multipart("/api/admin/product-images").file(file).header("Authorization", "Bearer " + admin))
            .andExpect(status().isOk()).andReturn();
        String url = mapper.readTree(result.getResponse().getContentAsString()).get("imageUrl").asText();
        try {
            mvc.perform(get(url)).andExpect(status().isOk()).andExpect(content().contentType("image/png"));
        } finally {
            java.nio.file.Files.deleteIfExists(java.nio.file.Path.of("target/test-images", url.substring("/api/images/".length())));
        }
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper mapper;

    @Autowired
    AuthService users;

    @Test
    void storePoliciesAndSizeChartsArePublicAndLocalSizingMatchesProvidedMeasurements() throws Exception {
        mvc.perform(get("/api/size-charts")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(4));
        mvc.perform(get("/api/store-info")).andExpect(status().isOk()).andExpect(jsonPath("$.contact.hotline").value("0982655491"));
        var advice=postJson("/api/ai/chat",Map.of("message","Tư vấn size", "sizeChartCode","SIZE_DAM", "bustCm",84,"waistCm",66,"hipCm",90),token,200);
        assertEquals("M",advice.get("suggestedSize").asText());
        advice=postJson("/api/ai/chat",Map.of("message","Tư vấn size", "sizeChartCode","SIZE_DAM", "bustCm",120,"waistCm",66,"hipCm",90),token,200);
        assertTrue(advice.get("suggestedSize").isNull());
        var faq=postJson("/api/ai/chat",Map.of("message","Chính sách đổi trả và hotline"),token,200);
        assertTrue(faq.get("answer").asText().contains("7 ngày"));
        assertTrue(faq.get("answer").asText().contains("0982655491"));
        var cheap=postJson("/api/ai/chat",Map.of("message","Tôi cần áo dưới 1đ"),token,200);
        assertTrue(cheap.get("products").isEmpty());
    }

    private JsonNode advisor(String question, JsonNode previous) throws Exception {
        var request = new HashMap<String, Object>();
        request.put("message", question);
        if (previous != null) request.put("context", previous.get("context"));
        return postJson("/api/ai/chat", request, token, 200);
    }

    @Test
    void advisorKeepsSizeIntentAndConfirmsOnlyAgainstSelectedProductChart() throws Exception {
        var outfits = advisor("Gợi ý trang phục đi làm dưới 900 nghìn", null);
        assertEquals("OUTFIT", outfits.at("/context/intent").asText());
        assertFalse(outfits.get("products").isEmpty());

        var estimate = advisor("Tôi cao 158 cm và nặng 45 kg", outfits);
        assertEquals("SIZE", estimate.at("/context/intent").asText());
        assertEquals("SELECT_PRODUCT", estimate.at("/context/stage").asText());
        assertEquals(outfits.at("/context/suggestedProductIds"), estimate.at("/context/suggestedProductIds"));
        assertEquals(158, estimate.at("/context/measurements/heightCm").asInt());
        assertEquals(45, estimate.at("/context/measurements/weightKg").asInt());

        var selected = advisor("Tôi chọn Đầm cổ tròn gân dọc phối ren", estimate);
        assertEquals("SIZE", selected.at("/context/intent").asText());
        assertEquals("ASK_MEASUREMENTS", selected.at("/context/stage").asText());
        assertEquals("SIZE_DAM", selected.at("/sizeAdvice/chartCode").asText());
        assertEquals("Đầm cổ tròn gân dọc phối ren", selected.at("/products/0/productName").asText());
        assertTrue(selected.get("suggestedSize").isNull());
        assertTrue(selected.get("answer").asText().contains("vòng ba"));

        var partial = advisor("Vòng ngực 84 cm, eo 66 cm", selected);
        assertTrue(partial.get("suggestedSize").isNull());
        assertEquals(158, partial.at("/context/measurements/heightCm").asInt());
        assertEquals(84, partial.at("/context/measurements/bustCm").asInt());
        var complete = advisor("Vòng ba 90 cm", partial);
        assertEquals("M", complete.get("suggestedSize").asText());
        assertEquals(selected.at("/context/productId"), complete.at("/context/productId"));

        var changed = advisor("Gợi ý trang phục dự tiệc cưới", selected);
        assertEquals("OUTFIT", changed.at("/context/intent").asText());
        assertTrue(changed.at("/context/productId").isNull());
        var fresh = advisor("Vòng ba 90 cm", null);
        assertTrue(fresh.at("/context/productId").isNull());
        assertTrue(fresh.at("/context/measurements/heightCm").isNull());
    }

    @Test
    void advisorFindsCatalogNameAndAsksForConfirmationWhenNamesOverlap() throws Exception {
        var exact = advisor("Tôi muốn được tư vấn về sản phẩm Áo thun tăm tay dài cổ tròn.", null);
        assertEquals("ASK_PURPOSE", exact.at("/context/stage").asText());
        assertEquals("Áo thun tăm dài tay cổ tròn", exact.at("/products/0/productName").asText());
        assertEquals("/assets/photos/product-4.jpg", exact.at("/products/0/images/0/imageUrl").asText());
        assertTrue(exact.get("answer").asText().contains("chất liệu"));
        assertEquals("MATERIAL", advisor("Chất liệu?", exact).at("/context/intent").asText());
        assertEquals("COLOR", advisor("Có những màu nào?", exact).at("/context/intent").asText());
        assertEquals("STYLING", advisor("Cách phối đồ?", exact).at("/context/intent").asText());
        assertEquals("POLICY", advisor("Chính sách đổi trả?", exact).at("/context/intent").asText());

        var missing = advisor("Tôi muốn tư vấn về sản phẩm Áo nhung ngân hà", exact);
        assertTrue(missing.get("products").isEmpty());
        assertTrue(missing.get("answer").asText().contains("chưa tìm thấy"));

        var ambiguous = advisor("Tìm đầm cổ", null);
        assertEquals("CONFIRM_PRODUCT", ambiguous.at("/context/stage").asText());
        assertTrue(ambiguous.get("products").size() > 1);
        var confirmed = advisor("Mẫu thứ 2", ambiguous);
        assertEquals(ambiguous.at("/products/1/productId"), confirmed.at("/context/productId"));
        assertEquals(1, confirmed.get("products").size());
    }

    @Test
    void adminReportsAndBehaviorUseTheSameAuthorizationAsOrders() throws Exception {
        postJson("/api/products/4/views", Map.of(), token, 200);
        mvc.perform(get("/api/admin/reports").header("Authorization", "Bearer " + admin))
            .andExpect(status().isOk()).andExpect(jsonPath("$.bestSellers").isArray());
        mvc.perform(get("/api/admin/behavior").header("Authorization", "Bearer " + admin))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].productId").value(4))
            .andExpect(jsonPath("$[0].views").value(1));
        for (String endpoint : List.of("/api/admin/reports", "/api/admin/behavior", "/api/admin/orders")) {
            mvc.perform(get(endpoint)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
            mvc.perform(get(endpoint).header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.status").value(403));
        }
    }

    @Test
    void searchTrackingRequiresConsentAndCanBeDeleted() throws Exception {
        postJson("/api/search-events",Map.of("query","linen","consent",false),token,400);
        postJson("/api/search-events",Map.of("query","linen","consent",true),token,200);
        mvc.perform(get("/api/recommendations?personalized=true").header("Authorization","Bearer "+token)).andExpect(status().isOk());
        mvc.perform(delete("/api/interactions").header("Authorization","Bearer "+token)).andExpect(status().isOk());
    }

    @Test
    void chatOrderLookupCannotReadAnotherCustomersOrder() throws Exception {
        long id=order("COD","").get("orderId").asLong();
        var other=register("ai"+UUID.randomUUID().toString().replace("-", "").substring(0,12));
        postJson("/api/ai/chat",Map.of("message","Đơn hàng #"+id),other,404);
        var own=postJson("/api/ai/chat",Map.of("message","Đơn hàng #"+id),token,200);
        assertTrue(own.get("answer").asText().contains("Chờ xác nhận"));
    }

    @MockBean
    RegistrationMailService mail;

    private final Map<String, String> codes = new HashMap<>();

    private String token, admin;

    @BeforeEach
    void account() throws Exception {
        org.mockito.Mockito.doAnswer(invocation -> {
            codes.put(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        })
            .when(mail)
            .sendCode(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString());
        String name = "test" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        token = register(name);
        users.bootstrapAdmin("admin@test.local", "AdminTestPassword123");
        admin = json(
            mvc
                .perform(
                    post("/api/auth/login")
                        .contentType("application/json")
                        .content(
                            mapper.writeValueAsString(
                                Map.of("email", "admin@test.local", "password", "AdminTestPassword123")
                            )
                        )
                )
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8)
        )
            .get("accessToken")
            .asText();
    }

    private String register(String name) throws Exception {
        mvc.perform(
            post("/api/auth/register/email-code")
                .contentType("application/json")
                .content(mapper.writeValueAsString(Map.of("email", name + "@test.local")))
        ).andExpect(status().isOk());
        return json(
            mvc
                .perform(
                    post("/api/auth/register")
                        .contentType("application/json")
                        .content(
                            mapper.writeValueAsString(
                                Map.of(
                                    "email",
                                    name + "@test.local",
                                    "password",
                                    "TestPassword123",
                                    "fullName",
                                    "Test Customer",
                                    "username",
                                    name,
                                    "phoneNumber",
                                    "0901234567",
                                    "verificationCode",
                                    codes.get(name + "@test.local")
                                )
                            )
                        )
                )
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8)
        )
            .get("accessToken")
            .asText();
    }

    private JsonNode json(String s) throws Exception {
        return mapper.readTree(s);
    }

    private JsonNode postJson(String path, Object body, String t, int expected) throws Exception {
        return json(
            mvc
                .perform(
                    post(path)
                        .header("Authorization", "Bearer " + t)
                        .contentType("application/json")
                        .content(mapper.writeValueAsString(body))
                )
                .andExpect(status().is(expected))
                .andReturn()
                .getResponse()
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8)
        );
    }

    private long address() throws Exception {
        return postJson(
            "/api/addresses",
            Map.of(
                "receiverName",
                "Customer",
                "phoneNumber",
                "0901234567",
                "province",
                "Ha Noi",
                "detailAddress",
                "123 Local Street",
                "isDefault",
                true
            ),
            token,
            200
        )
            .get("addressId")
            .asLong();
    }

    private JsonNode order(String method, String code) throws Exception {
        postJson("/api/carts/current/items", Map.of("variantId", 1, "quantity", 2), token, 200);
        return postJson(
            "/api/orders",
            Map.of("addressId", address(), "paymentMethod", method, "couponCode", code, "note", "test"),
            token,
            200
        );
    }

    private void transition(long id, String target, int expected) throws Exception {
        mvc.perform(
            patch("/api/admin/orders/" + id + "/status")
                .header("Authorization", "Bearer " + admin)
                .contentType("application/json")
                .content(mapper.writeValueAsString(Map.of("status", target)))
        ).andExpect(status().is(expected));
    }

    @Test
    void optionalVariantSizesUseFreesizeAndCanBeOrdered() throws Exception {
        List<Map<String, Object>> variants = new ArrayList<>();
        for (int n = 0; n < 3; n++) {
            Map<String, Object> variant = new HashMap<>();
            variant.put("color", "Màu " + n);
            variant.put("stockQuantity", 5);
            variant.put("sku", "OPTIONAL-SIZE-" + UUID.randomUUID());
            if (n == 1) variant.put("size", null);
            if (n == 2) variant.put("size", "   ");
            variants.add(variant);
        }
        var product = postJson(
            "/api/admin/products",
            Map.of(
                "categoryId",
                4,
                "productName",
                "Phụ kiện không phân kích cỡ",
                "gender",
                "Unisex",
                "price",
                100000,
                "status",
                "Active",
                "variants",
                variants,
                "images",
                List.of("/assets/photos/product-1.jpg")
            ),
            admin,
            200
        );
        assertEquals(3, product.get("variants").size());
        for (var variant : product.get("variants")) assertEquals("Freesize", variant.get("size").asText());
        long variantId = product.get("variants").get(0).get("variantId").asLong();
        var cart = postJson(
            "/api/carts/current/items",
            Map.of("variantId", variantId, "quantity", 1),
            token,
            200
        );
        assertEquals("Freesize", cart.get("items").get(0).get("size").asText());
        var order = postJson(
            "/api/orders",
            Map.of("addressId", address(), "paymentMethod", "COD"),
            token,
            200
        );
        assertEquals("Freesize", order.get("items").get(0).get("size").asText());
    }

    @Test
    void usernameLoginAndBlockingInvalidateExistingTokens() throws Exception {
        JsonNode me = json(
            mvc
                .perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8)
        );
        postJson(
            "/api/auth/login",
            Map.of("identifier", me.get("username").asText(), "password", "TestPassword123"),
            "",
            200
        );
        mvc.perform(
            patch("/api/admin/users/" + me.get("userId").asLong() + "/status")
                .header("Authorization", "Bearer " + admin)
                .contentType("application/json")
                .content("{\"status\":\"Blocked\"}")
        ).andExpect(status().isOk());
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token)).andExpect(
            status().isUnauthorized()
        );
    }

    @Test
    void filtersActiveProductsByBrandAndEffectivePriceBeforePagination() throws Exception {
        String prefix = "FilterQA" + UUID.randomUUID().toString().substring(0, 8);
        var regular = filterProduct(prefix, "Regular", prefix, 120, null, "Active");
        var discounted = filterProduct(prefix, "Discounted", prefix, 200, 100, "Active");
        filterProduct(prefix, "Above range", prefix, 121, null, "Active");
        filterProduct(prefix, "Different brand", prefix + "Other", 110, null, "Active");
        filterProduct(prefix, "Inactive", prefix + "Hidden", 110, null, "Inactive");

        var seen = new HashSet<Long>();
        for (int page = 0; page < 2; page++) {
            var result = mvc.perform(get("/api/products")
                .param("q", prefix).param("categoryId", "1").param("gender", "Female")
                .param("brand", prefix.toLowerCase(Locale.ROOT)).param("minPrice", "100").param("maxPrice", "120")
                .param("size", "1").param("page", Integer.toString(page)).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content.length()").value(1)).andReturn();
            seen.add(json(result.getResponse().getContentAsString()).get("content").get(0).get("productId").asLong());
        }
        assertEquals(Set.of(regular.get("productId").asLong(), discounted.get("productId").asLong()), seen);
        mvc.perform(get("/api/products/brands").header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", org.hamcrest.Matchers.hasItem(prefix)))
            .andExpect(jsonPath("$", org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem(prefix + "Hidden"))));
        mvc.perform(get("/api/products?minPrice=120&maxPrice=100").header("Authorization", "Bearer " + token))
            .andExpect(status().isBadRequest());
        mvc.perform(get("/api/products?maxPrice=-1").header("Authorization", "Bearer " + token))
            .andExpect(status().isBadRequest());
    }

    @Test
    void adminSearchesProductNamesAcrossPagesIncludingInactiveProducts() throws Exception {
        String prefix = "AdminSearch-" + UUID.randomUUID();
        filterProduct(prefix, "Áo 100% cotton", "FORME", 100, null, "Active");
        filterProduct(prefix, "Áo 100% linen", "FORME", 100, null, "Inactive");
        filterProduct(prefix, "Áo 1000 lụa", "FORME", 100, null, "Active");

        String query = "  " + prefix.toUpperCase(Locale.ROOT) + " ÁO 100%  ";
        Set<String> statuses = new HashSet<>();
        for (int page = 0; page < 2; page++) {
            var result = mvc.perform(get("/api/admin/products")
                .param("q", query).param("page", Integer.toString(page)).param("size", "1")
                .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andReturn();
            statuses.add(json(result.getResponse().getContentAsString()).at("/content/0/status").asText());
        }
        assertEquals(Set.of("Active", "Inactive"), statuses);
        mvc.perform(get("/api/admin/products").param("q", query).header("Authorization", "Bearer " + token))
            .andExpect(status().isForbidden());
    }

    private JsonNode filterProduct(String prefix, String name, String brand, int price, Integer salePrice, String status)
        throws Exception {
        var request = new HashMap<String, Object>(Map.of(
            "categoryId", 1, "productName", prefix + " " + name, "brand", brand,
            "price", price, "gender", "Female", "status", status,
            "variants", List.of(Map.of("size", "M", "color", "Navy", "stockQuantity", 2,
                "sku", prefix + "-" + name.replace(' ', '-')))
        ));
        if (salePrice != null) request.put("salePrice", salePrice);
        return postJson("/api/admin/products", request, admin, 200);
    }

    @Test
    void authorizationValidationAndOwnership() throws Exception {
        mvc.perform(get("/api/products")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/reports").header("Authorization", "Bearer " + token))
            .andExpect(status().isForbidden())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
        postJson("/api/carts/current/items", Map.of("variantId", 1, "quantity", 0), token, 400);
        long id = address();
        String other = register("other" + UUID.randomUUID().toString().substring(0, 8));
        postJson("/api/orders", Map.of("addressId", id, "paymentMethod", "COD"), other, 404);
        mvc.perform(get("/api/products?page=-1").header("Authorization", "Bearer " + token)).andExpect(
            status().isBadRequest()
        );
    }

    @Test
    void customerCanUseEachCouponOnlyOnceEvenAfterCancellation() throws Exception {
        postJson("/api/carts/current/items", Map.of("variantId", 1, "quantity", 2), token, 200);
        // A quote only previews the discount; it must not consume the customer's use.
        postJson("/api/orders/quote", Map.of("couponCode", "WELCOME10"), token, 200);
        postJson("/api/orders/quote", Map.of("couponCode", " welcome10 "), token, 200);
        long addressId = address();
        JsonNode first = postJson("/api/orders", Map.of("addressId", addressId,
            "paymentMethod", "COD", "couponCode", "WELCOME10"), token, 200);
        mvc.perform(get("/api/coupons").header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.couponCode == 'WELCOME10')]").isEmpty());
        postJson("/api/carts/current/items", Map.of("variantId", 1, "quantity", 2), token, 200);
        JsonNode failure = postJson("/api/orders/quote", Map.of("couponCode", " welcome10 "), token, 400);
        assertTrue(failure.get("detail").asText().contains("Bạn đã sử dụng mã giảm giá này"));
        postJson("/api/orders", Map.of("addressId", addressId, "paymentMethod", "COD",
            "couponCode", "WELCOME10"), token, 400);
        postJson("/api/orders/" + first.get("orderId").asLong() + "/cancel", Map.of(), token, 200);
        postJson("/api/orders/quote", Map.of("couponCode", "WELCOME10"), token, 400);
        postJson("/api/orders", Map.of("addressId", addressId, "paymentMethod", "COD",
            "couponCode", "WELCOME10"), token, 400);
        mvc.perform(get("/api/carts/current").header("Authorization", "Bearer " + token))
            .andExpect(jsonPath("$.items.length()").value(1));
        // Usage by one customer must not prevent another customer's first use.
        token = register("coupon" + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
        mvc.perform(get("/api/coupons").header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.couponCode == 'WELCOME10')]").isNotEmpty());
        order("COD", "WELCOME10");
        mvc.perform(get("/api/coupons"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.couponCode == 'WELCOME10')]").isNotEmpty());
    }

    @Test
    void checkoutOnlySelectedItemsUsesTheirPricesAndLeavesTheRestInCart() throws Exception {
        var first = postJson("/api/carts/current/items", Map.of("variantId", 1, "quantity", 1), token, 200)
            .get("items").get(0);
        var cart = postJson("/api/carts/current/items", Map.of("variantId", 5, "quantity", 2), token, 200);
        var remaining = cart.get("items").get(1);
        long selectedId = first.get("cartItemId").asLong();
        long remainingId = remaining.get("cartItemId").asLong();
        assertNotEquals(selectedId, remainingId);

        String other = register("select" + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
        long foreignId = postJson("/api/carts/current/items", Map.of("variantId", 1, "quantity", 1), other, 200)
            .get("items").get(0).get("cartItemId").asLong();
        postJson("/api/orders/quote", Map.of("cartItemIds", List.of()), token, 400);
        postJson("/api/orders/quote", Map.of("cartItemIds", List.of(selectedId, foreignId)), token, 400);
        postJson("/api/orders/quote", Map.of("cartItemIds", List.of(selectedId, selectedId)), token, 400);

        var selected = Map.of("cartItemIds", List.of(selectedId), "couponCode", "WELCOME10");
        var quote = postJson("/api/orders/quote", selected, token, 200);
        assertEquals(390000, quote.get("subtotal").asInt());
        assertEquals(30000, quote.get("shippingFee").asInt());
        assertEquals(39000, quote.get("discountAmount").asInt());
        long addressId = address();
        postJson("/api/orders", Map.of("addressId", addressId, "paymentMethod", "COD",
            "cartItemIds", List.of(foreignId)), token, 400);
        var order = postJson("/api/orders", Map.of("addressId", addressId, "paymentMethod", "COD",
            "couponCode", "WELCOME10", "cartItemIds", List.of(selectedId)), token, 200);
        assertEquals(quote.get("totalAmount").asInt(), order.get("totalAmount").asInt());
        assertEquals(1, order.get("items").size());
        assertEquals(1, order.get("items").get(0).get("variantId").asInt());
        mvc.perform(get("/api/carts/current").header("Authorization", "Bearer " + token))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].cartItemId").value((int) remainingId))
            .andExpect(jsonPath("$.items[0].quantity").value(2))
            .andExpect(jsonPath("$.items[0].stockQuantity").value(remaining.get("stockQuantity").asInt()));
        postJson("/api/orders", Map.of("addressId", addressId, "paymentMethod", "COD",
            "cartItemIds", List.of(selectedId)), token, 400);
    }

    @Test
    void checkoutUsesServerPricesAndCancellationRestoresStock() throws Exception {
        int before = json(
            mvc
                .perform(get("/api/products/1").header("Authorization", "Bearer " + token))
                .andReturn()
                .getResponse()
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8)
        )
            .get("variants")
            .get(0)
            .get("stockQuantity")
            .asInt();
        JsonNode o = order("COD", "WELCOME10");
        assertEquals(732000, o.get("totalAmount").asInt());
        assertEquals(78000, o.get("discountAmount").asInt());
        long id = o.get("orderId").asLong();
        postJson("/api/orders/" + id + "/cancel", Map.of(), token, 200);
        postJson("/api/orders/" + id + "/cancel", Map.of(), token, 400);
        int after = json(
            mvc
                .perform(get("/api/products/1").header("Authorization", "Bearer " + token))
                .andReturn()
                .getResponse()
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8)
        )
            .get("variants")
            .get(0)
            .get("stockQuantity")
            .asInt();
        assertEquals(before, after);
        mvc.perform(get("/api/carts/current").header("Authorization", "Bearer " + token)).andExpect(
            jsonPath("$.items").isEmpty()
        );
    }

    @Test
    void deliveredPurchaseAllowsSingleReviewAndCodSettles() throws Exception {
        var report = mvc.perform(get("/api/admin/reports").header("Authorization", "Bearer " + admin))
            .andExpect(status().isOk()).andReturn();
        long deliveredBefore = json(report.getResponse().getContentAsString()).get("deliveredOrders").asLong();
        postJson("/api/products/1/reviews", Map.of("rating", 5, "comment", "Great"), token, 403);
        JsonNode o = order("COD", "");
        long id = o.get("orderId").asLong();
        mvc.perform(get("/api/products/1/reviews/eligibility").header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.canReview").value(false));
        postJson("/api/products/1/reviews", Map.of("rating", 5, "comment", "Pending order"), token, 403);
        transition(id, "Delivered", 400);
        transition(id, "Confirmed", 200);
        postJson("/api/products/1/reviews", Map.of("rating", 5, "comment", "Confirmed order"), token, 403);
        transition(id, "Shipping", 200);
        postJson("/api/products/1/reviews", Map.of("rating", 5, "comment", "Shipping order"), token, 403);
        transition(id, "Delivered", 200);
        mvc.perform(get("/api/admin/reports").header("Authorization", "Bearer " + admin))
            .andExpect(status().isOk()).andExpect(jsonPath("$.deliveredOrders").value(deliveredBefore + 1));
        mvc.perform(get("/api/products/1/reviews/eligibility").header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.canReview").value(true));
        String other = register("reviewer" + UUID.randomUUID().toString().substring(0, 8));
        postJson(
            "/api/products/1/reviews",
            Map.of("rating", 5, "comment", "Someone else's order"),
            other,
            403
        );
        mvc.perform(get("/api/products/1/reviews/eligibility").header("Authorization", "Bearer " + other))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.canReview").value(false));
        postJson("/api/products/2/reviews", Map.of("rating", 5, "comment", "Not purchased"), token, 403);
        mvc.perform(get("/api/orders/" + id).header("Authorization", "Bearer " + token)).andExpect(
            jsonPath("$.payment.paymentStatus").value("Paid")
        );
        postJson("/api/products/1/reviews", Map.of("rating", 5, "comment", "Comfortable"), token, 200);
        postJson("/api/products/1/reviews", Map.of("rating", 5, "comment", "Again"), token, 409);
        mvc.perform(get("/api/products/1/reviews/eligibility").header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.canReview").value(false))
            .andExpect(jsonPath("$.alreadyReviewed").value(true));
    }

    @Test
    void deliveredBuyerCanAttachAnActualImageToAReview() throws Exception {
        var bytes = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(
            new java.awt.image.BufferedImage(10, 8, java.awt.image.BufferedImage.TYPE_INT_RGB), "png", bytes
        );
        var photo = new org.springframework.mock.web.MockMultipartFile("image", "photo.png", "image/png", bytes.toByteArray());
        var requestPath = "/api/products/1/reviews";
        long id = order("COD", "").get("orderId").asLong();
        mvc.perform(multipart(requestPath).file(photo).param("rating", "5").param("comment", "Ảnh thật")
            .header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
        for (String step : List.of("Confirmed", "Shipping", "Delivered")) transition(id, step, 200);

        var fake = new org.springframework.mock.web.MockMultipartFile("image", "fake.png", "image/png", new byte[]{1, 2, 3});
        mvc.perform(multipart(requestPath).file(fake).param("rating", "5").param("comment", "Ảnh lỗi")
            .header("Authorization", "Bearer " + token)).andExpect(status().isBadRequest());

        var result = mvc.perform(multipart(requestPath).file(photo).param("rating", "5").param("comment", "Ảnh thật")
            .header("Authorization", "Bearer " + token)).andExpect(status().isOk()).andReturn();
        String url = json(result.getResponse().getContentAsString()).get("imageUrl").asText();
        assertTrue(url.startsWith("/api/images/"));
        mvc.perform(get(url)).andExpect(status().isOk()).andExpect(content().contentType("image/png"));
        mvc.perform(multipart(requestPath).file(photo).param("rating", "4").param("comment", "Lần hai")
            .header("Authorization", "Bearer " + token)).andExpect(status().isConflict());
    }

    @Test
    void cancelledPurchaseCannotBeReviewed() throws Exception {
        long id = order("COD", "").get("orderId").asLong();
        postJson("/api/orders/" + id + "/cancel", Map.of(), token, 200);
        postJson("/api/products/1/reviews", Map.of("rating", 5, "comment", "Cancelled order"), token, 403);
        mvc.perform(get("/api/products/1/reviews/eligibility").header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.canReview").value(false));
    }

    @Autowired
    com.learnflow.backend.order.PaymentRepository payments;

    @Test
    void demoQrIsPrivateToOwnerAndCannotSettleManualPayments() throws Exception {
        long id = order("DemoQR", "").get("orderId").asLong();
        String other = register("other" + UUID.randomUUID().toString().substring(0, 8));
        postJson("/api/orders/" + id + "/demo-payment", Map.of(), other, 404);
        mvc.perform(post("/api/orders/" + id + "/demo-payment")).andExpect(status().isUnauthorized());
        var session = postJson("/api/orders/" + id + "/demo-payment", Map.of(), token, 200);
        String code = session.get("token").asText();
        var preview = postJson("/api/demo-payments/view", Map.of("token", code), "", 200);
        assertFalse(preview.has("shippingAddress"));
        assertFalse(preview.has("receiverPhone"));
        assertTrue(preview.get("token").isNull());
        assertEquals(64, payments.findByOrderId(id).orElseThrow().demoTokenHash.length());
        assertNotEquals(code, payments.findByOrderId(id).orElseThrow().demoTokenHash);
        var paid = postJson(
            "/api/demo-payments/complete",
            Map.of("token", code, "outcome", "Paid", "amount", 1),
            "",
            200
        );
        assertEquals(session.get("amount"), paid.get("amount"));
        assertEquals("Paid", paid.get("paymentStatus").asText());
        String tx = payments.findByOrderId(id).orElseThrow().transactionId;
        assertTrue(tx.startsWith("DEMO-"));
        postJson("/api/demo-payments/complete", Map.of("token", code, "outcome", "Paid"), "", 200);
        assertEquals(tx, payments.findByOrderId(id).orElseThrow().transactionId);
        postJson("/api/demo-payments/complete", Map.of("token", code, "outcome", "Failed"), "", 400);
        postJson("/api/orders/" + id + "/demo-payment", Map.of(), token, 400);
        transition(id, "Confirmed", 200);
        transition(id, "Shipping", 200);
        long manual = order("VietQR", "").get("orderId").asLong();
        postJson("/api/orders/" + manual + "/demo-payment", Map.of(), token, 400);
    }

    @Test
    void demoFailureCanRetryAndRotatingQrInvalidatesPreviousSession() throws Exception {
        long id = order("DemoQR", "").get("orderId").asLong();
        String first = postJson("/api/orders/" + id + "/demo-payment", Map.of(), token, 200)
            .get("token")
            .asText();
        postJson("/api/demo-payments/complete", Map.of("token", first, "outcome", "Failed"), "", 200);
        transition(id, "Confirmed", 200);
        transition(id, "Shipping", 400);
        String second = postJson("/api/orders/" + id + "/demo-payment", Map.of(), token, 200)
            .get("token")
            .asText();
        assertNotEquals(first, second);
        postJson("/api/demo-payments/complete", Map.of("token", first, "outcome", "Paid"), "", 404);
        postJson("/api/demo-payments/complete", Map.of("token", second, "outcome", "Paid"), "", 200);
        transition(id, "Shipping", 200);
    }

    @Test
    void demoQrRejectsExpiredCancelledAndMalformedRequests() throws Exception {
        long id = order("DemoQR", "").get("orderId").asLong();
        String code = postJson("/api/orders/" + id + "/demo-payment", Map.of(), token, 200)
            .get("token")
            .asText();
        var payment = payments.findByOrderId(id).orElseThrow();
        payment.demoExpiresAt = java.time.Instant.parse("2000-01-01T00:00:00Z");
        payments.saveAndFlush(payment);
        postJson("/api/demo-payments/complete", Map.of("token", code, "outcome", "Paid"), "", 400);
        postJson("/api/demo-payments/view", Map.of("token", "invalid"), "", 400);
        postJson("/api/demo-payments/complete", Map.of("token", code), "", 400);
        String fresh = postJson("/api/orders/" + id + "/demo-payment", Map.of(), token, 200)
            .get("token")
            .asText();
        postJson("/api/orders/" + id + "/cancel", Map.of(), token, 200);
        postJson("/api/demo-payments/complete", Map.of("token", fresh, "outcome", "Paid"), "", 400);
        assertEquals("Failed", payments.findByOrderId(id).orElseThrow().paymentStatus);
        postJson("/api/orders/" + id + "/demo-payment", Map.of(), token, 400);
    }

    @Test
    void pendingOnlinePaymentCannotShip() throws Exception {
        long id = order("VietQR", "").get("orderId").asLong();
        transition(id, "Confirmed", 200);
        transition(id, "Shipping", 400);
        postJson(
            "/api/admin/orders/" + id + "/payment",
            Map.of("transactionId", "BANK-LOCAL-123"),
            admin,
            200
        );
        transition(id, "Shipping", 200);
    }

    @Test
    void failedCheckoutRollsBackAndKeepsCart() throws Exception {
        postJson("/api/carts/current/items", Map.of("variantId", 1, "quantity", 99), token, 400);
        postJson("/api/carts/current/items", Map.of("variantId", 1, "quantity", 1), token, 200);
        postJson(
            "/api/orders",
            Map.of("addressId", address(), "paymentMethod", "COD", "couponCode", "MISSING"),
            token,
            400
        );
        mvc.perform(get("/api/carts/current").header("Authorization", "Bearer " + token)).andExpect(
            jsonPath("$.items[0].quantity").value(1)
        );
    }

    @Test
    void aiDisabledAndOrderLookupProtectsOwnership() throws Exception {
        postJson("/api/ai/chat", Map.of("message", "Help me choose"), token, 200);
        long id = order("COD", "").get("orderId").asLong();
        String other = register("other" + UUID.randomUUID().toString().substring(0, 8));
        postJson("/api/ai/chat", Map.of("message", "Track", "orderId", id), other, 404);
    }

    @Test
    void photographedColorsHaveDifferentImagesAndCartUsesSelectedColor() throws Exception {
        for (long productId = 1; productId <= 8; productId++) {
            JsonNode product = json(
                mvc
                    .perform(get("/api/products/" + productId).header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andReturn()
                    .getResponse()
                    .getContentAsString(java.nio.charset.StandardCharsets.UTF_8)
            );
            Set<String> colors = new HashSet<>();
            Set<String> photos = new HashSet<>();
            for (var variant : product.get("variants")) {
                colors.add(variant.get("color").asText());
                assertTrue(variant.get("imageUrl").asText().startsWith("/assets/photos/"));
                photos.add(variant.get("imageUrl").asText());
            }
            assertTrue(colors.size() >= 2);
            assertEquals(colors.size(), photos.size());
        }
        JsonNode product = json(
            mvc
                .perform(get("/api/products/1").header("Authorization", "Bearer " + token))
                .andReturn()
                .getResponse()
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8)
        );
        JsonNode pink = null;
        for (var variant : product.get("variants"))
            if (variant.get("color").asText().equals("Hồng đỗ")) {
                pink = variant;
                break;
            }
        assertNotNull(pink);
        JsonNode cart = postJson(
            "/api/carts/current/items",
            Map.of("variantId", pink.get("variantId").asLong(), "quantity", 1),
            token,
            200
        );
        assertEquals(pink.get("imageUrl").asText(), cart.get("items").get(0).get("imageUrl").asText());
        assertEquals("Hồng đỗ", cart.get("items").get(0).get("color").asText());
        var order = postJson("/api/orders", Map.of("addressId", address(), "paymentMethod", "COD"), token, 200);
        String photo = pink.get("imageUrl").asText();
        long id = order.get("orderId").asLong();
        assertEquals(photo, order.get("items").get(0).get("imageUrl").asText());
        mvc.perform(get("/api/orders").header("Authorization", "Bearer " + token))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].items[0].imageUrl").value(photo));
        mvc.perform(get("/api/orders/{id}", id).header("Authorization", "Bearer " + token))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].imageUrl").value(photo));
    }
}
