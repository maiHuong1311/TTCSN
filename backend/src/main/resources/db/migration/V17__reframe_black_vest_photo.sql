-- Use the wider photo under a new URL so existing browser caches pick it up.
UPDATE product_image
SET image_url = '/assets/photos/forme-dec26/vest-2-v2.jpg'
WHERE image_url = '/assets/photos/forme-dec26/vest-2.jpg';

UPDATE product_variant
SET image_url = '/assets/photos/forme-dec26/vest-2-v2.jpg'
WHERE image_url = '/assets/photos/forme-dec26/vest-2.jpg';
