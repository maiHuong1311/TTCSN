-- Add the eight December FORME samples without replacing any existing catalog rows.
-- Prices and stock are sample values; each color has its own photo.

INSERT INTO product (
    category_id, product_name, description, brand, material, gender,
    price, sale_price, status, size_chart_code, created_at, updated_at
)
SELECT 1, 'Áo gile cổ vuông cúc bọc', 'Gile dáng chiết eo, cổ vuông và bốn cúc bọc đồng màu. Gấu vạt nhọn tạo điểm nhấn khi mặc riêng hoặc phối với sơ mi.', 'FORME', 'Linen pha', 'Female', 529000, 479000, 'Active', 'SIZE_AO_NU',
    CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)
WHERE NOT EXISTS (SELECT 1 FROM product WHERE LOWER(TRIM(product_name)) = LOWER('Áo gile cổ vuông cúc bọc'));
SET @forme_new_id = IF(ROW_COUNT() = 1, LAST_INSERT_ID(), NULL);

INSERT INTO product_image (product_id, image_url, is_primary)
SELECT @forme_new_id, '/assets/photos/forme-dec26/vest-1.jpg', TRUE WHERE @forme_new_id IS NOT NULL
UNION ALL
SELECT @forme_new_id, '/assets/photos/forme-dec26/vest-2.jpg', FALSE WHERE @forme_new_id IS NOT NULL;

INSERT INTO product_variant (product_id, size, color, stock_quantity, sku, image_url)
SELECT @forme_new_id, sizes.size, colors.color, sizes.stock,
    CONCAT('FRM-D26-01-C', colors.color_no, '-', UPPER(sizes.size)), colors.image_url
FROM (
    SELECT 1 AS color_no, 'Be yến mạch' AS color, '/assets/photos/forme-dec26/vest-1.jpg' AS image_url
    UNION ALL SELECT 2, 'Đen', '/assets/photos/forme-dec26/vest-2.jpg'
) colors
CROSS JOIN (
    SELECT 'S' AS size, 10 AS stock UNION ALL
    SELECT 'M', 16 UNION ALL SELECT 'L', 12 UNION ALL SELECT 'XL', 8
) sizes
WHERE @forme_new_id IS NOT NULL;

INSERT INTO product (
    category_id, product_name, description, brand, material, gender,
    price, sale_price, status, size_chart_code, created_at, updated_at
)
SELECT 1, 'Áo peplum cổ V tay lỡ', 'Áo cổ V với tay lỡ hơi phồng và đường cắt eo. Tà peplum xòe nhẹ, dễ phối cùng quần tây hoặc chân váy suông.', 'FORME', 'Crepe mềm', 'Female', 489000, NULL, 'Active', 'SIZE_AO_NU',
    CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)
WHERE NOT EXISTS (SELECT 1 FROM product WHERE LOWER(TRIM(product_name)) = LOWER('Áo peplum cổ V tay lỡ'));
SET @forme_new_id = IF(ROW_COUNT() = 1, LAST_INSERT_ID(), NULL);

INSERT INTO product_image (product_id, image_url, is_primary)
SELECT @forme_new_id, '/assets/photos/forme-dec26/peplum-1.jpg', TRUE WHERE @forme_new_id IS NOT NULL
UNION ALL
SELECT @forme_new_id, '/assets/photos/forme-dec26/peplum-2.jpg', FALSE WHERE @forme_new_id IS NOT NULL;

INSERT INTO product_variant (product_id, size, color, stock_quantity, sku, image_url)
SELECT @forme_new_id, sizes.size, colors.color, sizes.stock,
    CONCAT('FRM-D26-02-C', colors.color_no, '-', UPPER(sizes.size)), colors.image_url
FROM (
    SELECT 1 AS color_no, 'Hồng mauve' AS color, '/assets/photos/forme-dec26/peplum-1.jpg' AS image_url
    UNION ALL SELECT 2, 'Trắng kem', '/assets/photos/forme-dec26/peplum-2.jpg'
) colors
CROSS JOIN (
    SELECT 'S' AS size, 10 AS stock UNION ALL
    SELECT 'M', 16 UNION ALL SELECT 'L', 12 UNION ALL SELECT 'XL', 8
) sizes
WHERE @forme_new_id IS NOT NULL;

INSERT INTO product (
    category_id, product_name, description, brand, material, gender,
    price, sale_price, status, size_chart_code, created_at, updated_at
)
SELECT 1, 'Áo khoác denim cổ tròn cúc bạc', 'Áo khoác denim dáng ngắn, cổ tròn không ve với hai túi ngực và cúc màu bạc. Có thể khoác ngoài áo thun hoặc đầm trơn.', 'FORME', 'Denim cotton', 'Female', 739000, 669000, 'Active', 'SIZE_AO_NU',
    CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)
WHERE NOT EXISTS (SELECT 1 FROM product WHERE LOWER(TRIM(product_name)) = LOWER('Áo khoác denim cổ tròn cúc bạc'));
SET @forme_new_id = IF(ROW_COUNT() = 1, LAST_INSERT_ID(), NULL);

INSERT INTO product_image (product_id, image_url, is_primary)
SELECT @forme_new_id, '/assets/photos/forme-dec26/denim-jacket-1.jpg', TRUE WHERE @forme_new_id IS NOT NULL
UNION ALL
SELECT @forme_new_id, '/assets/photos/forme-dec26/denim-jacket-2.jpg', FALSE WHERE @forme_new_id IS NOT NULL;

INSERT INTO product_variant (product_id, size, color, stock_quantity, sku, image_url)
SELECT @forme_new_id, sizes.size, colors.color, sizes.stock,
    CONCAT('FRM-D26-03-C', colors.color_no, '-', UPPER(sizes.size)), colors.image_url
FROM (
    SELECT 1 AS color_no, 'Xanh denim' AS color, '/assets/photos/forme-dec26/denim-jacket-1.jpg' AS image_url
    UNION ALL SELECT 2, 'Đen bạc', '/assets/photos/forme-dec26/denim-jacket-2.jpg'
) colors
CROSS JOIN (
    SELECT 'S' AS size, 10 AS stock UNION ALL
    SELECT 'M', 16 UNION ALL SELECT 'L', 12 UNION ALL SELECT 'XL', 8
) sizes
WHERE @forme_new_id IS NOT NULL;

INSERT INTO product (
    category_id, product_name, description, brand, material, gender,
    price, sale_price, status, size_chart_code, created_at, updated_at
)
SELECT 2, 'Quần jeans barrel cạp cao', 'Quần jeans cạp cao, ống cong rộng ở gối và thu nhẹ về cổ chân. Đường may cong hai bên làm nổi bật phom barrel.', 'FORME', 'Denim cotton', 'Female', 629000, NULL, 'Active', 'SIZE_QUAN_NU',
    CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)
WHERE NOT EXISTS (SELECT 1 FROM product WHERE LOWER(TRIM(product_name)) = LOWER('Quần jeans barrel cạp cao'));
SET @forme_new_id = IF(ROW_COUNT() = 1, LAST_INSERT_ID(), NULL);

INSERT INTO product_image (product_id, image_url, is_primary)
SELECT @forme_new_id, '/assets/photos/forme-dec26/barrel-jeans-1.jpg', TRUE WHERE @forme_new_id IS NOT NULL
UNION ALL
SELECT @forme_new_id, '/assets/photos/forme-dec26/barrel-jeans-2.jpg', FALSE WHERE @forme_new_id IS NOT NULL;

INSERT INTO product_variant (product_id, size, color, stock_quantity, sku, image_url)
SELECT @forme_new_id, sizes.size, colors.color, sizes.stock,
    CONCAT('FRM-D26-04-C', colors.color_no, '-', UPPER(sizes.size)), colors.image_url
FROM (
    SELECT 1 AS color_no, 'Xanh indigo' AS color, '/assets/photos/forme-dec26/barrel-jeans-1.jpg' AS image_url
    UNION ALL SELECT 2, 'Trắng ngà', '/assets/photos/forme-dec26/barrel-jeans-2.jpg'
) colors
CROSS JOIN (
    SELECT 'S' AS size, 10 AS stock UNION ALL
    SELECT 'M', 16 UNION ALL SELECT 'L', 12 UNION ALL SELECT 'XL', 8
) sizes
WHERE @forme_new_id IS NOT NULL;

INSERT INTO product (
    category_id, product_name, description, brand, material, gender,
    price, sale_price, status, size_chart_code, created_at, updated_at
)
SELECT 2, 'Quần tây ống loe xẻ gấu', 'Quần tây cạp cao, có ly ủi và ống loe nhẹ từ gối. Đường xẻ nhỏ phía trước gấu giúp để lộ mũi giày.', 'FORME', 'Vải tuytsi pha', 'Female', 589000, NULL, 'Active', 'SIZE_QUAN_NU',
    CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)
WHERE NOT EXISTS (SELECT 1 FROM product WHERE LOWER(TRIM(product_name)) = LOWER('Quần tây ống loe xẻ gấu'));
SET @forme_new_id = IF(ROW_COUNT() = 1, LAST_INSERT_ID(), NULL);

INSERT INTO product_image (product_id, image_url, is_primary)
SELECT @forme_new_id, '/assets/photos/forme-dec26/flare-trousers-1.jpg', TRUE WHERE @forme_new_id IS NOT NULL
UNION ALL
SELECT @forme_new_id, '/assets/photos/forme-dec26/flare-trousers-2.jpg', FALSE WHERE @forme_new_id IS NOT NULL;

INSERT INTO product_variant (product_id, size, color, stock_quantity, sku, image_url)
SELECT @forme_new_id, sizes.size, colors.color, sizes.stock,
    CONCAT('FRM-D26-05-C', colors.color_no, '-', UPPER(sizes.size)), colors.image_url
FROM (
    SELECT 1 AS color_no, 'Xám than' AS color, '/assets/photos/forme-dec26/flare-trousers-1.jpg' AS image_url
    UNION ALL SELECT 2, 'Nâu chocolate', '/assets/photos/forme-dec26/flare-trousers-2.jpg'
) colors
CROSS JOIN (
    SELECT 'S' AS size, 10 AS stock UNION ALL
    SELECT 'M', 16 UNION ALL SELECT 'L', 12 UNION ALL SELECT 'XL', 8
) sizes
WHERE @forme_new_id IS NOT NULL;

INSERT INTO product (
    category_id, product_name, description, brand, material, gender,
    price, sale_price, status, size_chart_code, created_at, updated_at
)
SELECT 3, 'Chân váy satin midi cắt xéo', 'Chân váy satin dài ngang bắp chân. Thân váy cắt xéo tạo độ rủ tự nhiên, vừa vặn ở hông và xòe nhẹ về gấu.', 'FORME', 'Satin', 'Female', 549000, 499000, 'Active', 'SIZE_CHAN_VAY',
    CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)
WHERE NOT EXISTS (SELECT 1 FROM product WHERE LOWER(TRIM(product_name)) = LOWER('Chân váy satin midi cắt xéo'));
SET @forme_new_id = IF(ROW_COUNT() = 1, LAST_INSERT_ID(), NULL);

INSERT INTO product_image (product_id, image_url, is_primary)
SELECT @forme_new_id, '/assets/photos/forme-dec26/satin-skirt-1.jpg', TRUE WHERE @forme_new_id IS NOT NULL
UNION ALL
SELECT @forme_new_id, '/assets/photos/forme-dec26/satin-skirt-2.jpg', FALSE WHERE @forme_new_id IS NOT NULL;

INSERT INTO product_variant (product_id, size, color, stock_quantity, sku, image_url)
SELECT @forme_new_id, sizes.size, colors.color, sizes.stock,
    CONCAT('FRM-D26-06-C', colors.color_no, '-', UPPER(sizes.size)), colors.image_url
FROM (
    SELECT 1 AS color_no, 'Xanh ô liu' AS color, '/assets/photos/forme-dec26/satin-skirt-1.jpg' AS image_url
    UNION ALL SELECT 2, 'Be champagne', '/assets/photos/forme-dec26/satin-skirt-2.jpg'
) colors
CROSS JOIN (
    SELECT 'S' AS size, 10 AS stock UNION ALL
    SELECT 'M', 16 UNION ALL SELECT 'L', 12 UNION ALL SELECT 'XL', 8
) sizes
WHERE @forme_new_id IS NOT NULL;

INSERT INTO product (
    category_id, product_name, description, brand, material, gender,
    price, sale_price, status, size_chart_code, created_at, updated_at
)
SELECT 3, 'Đầm midi cổ yếm xếp ly eo', 'Đầm midi cổ yếm với phần thân trên ôm nhẹ, ly chéo ở eo và chân váy xòe. Phù hợp tiệc tối hoặc những dịp cần trang phục chỉn chu.', 'FORME', 'Crepe dệt', 'Female', 769000, NULL, 'Active', 'SIZE_DAM',
    CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)
WHERE NOT EXISTS (SELECT 1 FROM product WHERE LOWER(TRIM(product_name)) = LOWER('Đầm midi cổ yếm xếp ly eo'));
SET @forme_new_id = IF(ROW_COUNT() = 1, LAST_INSERT_ID(), NULL);

INSERT INTO product_image (product_id, image_url, is_primary)
SELECT @forme_new_id, '/assets/photos/forme-dec26/halter-dress-1.jpg', TRUE WHERE @forme_new_id IS NOT NULL
UNION ALL
SELECT @forme_new_id, '/assets/photos/forme-dec26/halter-dress-2.jpg', FALSE WHERE @forme_new_id IS NOT NULL;

INSERT INTO product_variant (product_id, size, color, stock_quantity, sku, image_url)
SELECT @forme_new_id, sizes.size, colors.color, sizes.stock,
    CONCAT('FRM-D26-07-C', colors.color_no, '-', UPPER(sizes.size)), colors.image_url
FROM (
    SELECT 1 AS color_no, 'Xanh navy' AS color, '/assets/photos/forme-dec26/halter-dress-1.jpg' AS image_url
    UNION ALL SELECT 2, 'Đỏ rượu', '/assets/photos/forme-dec26/halter-dress-2.jpg'
) colors
CROSS JOIN (
    SELECT 'S' AS size, 10 AS stock UNION ALL
    SELECT 'M', 16 UNION ALL SELECT 'L', 12 UNION ALL SELECT 'XL', 8
) sizes
WHERE @forme_new_id IS NOT NULL;

INSERT INTO product (
    category_id, product_name, description, brand, material, gender,
    price, sale_price, status, size_chart_code, created_at, updated_at
)
SELECT 4, 'Túi đeo vai bán nguyệt da mờ', 'Túi bán nguyệt nhỏ gọn có quai vai ngắn, khóa kéo trên miệng và đường chỉ đồng màu. Bề mặt da PU mờ dễ phối với đồ công sở hoặc dạo phố.', 'FORME', 'Da PU', 'Female', 459000, NULL, 'Active', NULL,
    CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)
WHERE NOT EXISTS (SELECT 1 FROM product WHERE LOWER(TRIM(product_name)) = LOWER('Túi đeo vai bán nguyệt da mờ'));
SET @forme_new_id = IF(ROW_COUNT() = 1, LAST_INSERT_ID(), NULL);

INSERT INTO product_image (product_id, image_url, is_primary)
SELECT @forme_new_id, '/assets/photos/forme-dec26/crescent-bag-1.jpg', TRUE WHERE @forme_new_id IS NOT NULL
UNION ALL
SELECT @forme_new_id, '/assets/photos/forme-dec26/crescent-bag-2.jpg', FALSE WHERE @forme_new_id IS NOT NULL;

INSERT INTO product_variant (product_id, size, color, stock_quantity, sku, image_url)
SELECT @forme_new_id, sizes.size, colors.color, sizes.stock,
    CONCAT('FRM-D26-08-C', colors.color_no, '-', UPPER(sizes.size)), colors.image_url
FROM (
    SELECT 1 AS color_no, 'Nâu cognac' AS color, '/assets/photos/forme-dec26/crescent-bag-1.jpg' AS image_url
    UNION ALL SELECT 2, 'Xanh ô liu đậm', '/assets/photos/forme-dec26/crescent-bag-2.jpg'
) colors
CROSS JOIN (
    SELECT 'Freesize' AS size, 15 AS stock
) sizes
WHERE @forme_new_id IS NOT NULL;
