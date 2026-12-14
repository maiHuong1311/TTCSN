import { useEffect, useRef, useState } from 'react';
import { useLocation } from 'react-router-dom';
import type { OrderItem } from '../../types/domain';
import { OrderItemPhoto } from './OrderItemSummary';
import { ReviewPanel } from '../catalog/ReviewPanel';

export const orderReviewsId = 'order-reviews';

export function OrderReviews({ items }: { items: OrderItem[] }) {
  const products = [...new Map(items.map((item) => [item.productId, item])).values()];
  const [productId, setProductId] = useState(products[0]?.productId);
  const { hash } = useLocation();
  const heading = useRef<HTMLHeadingElement>(null);
  useEffect(() => {
    if (hash === '#' + orderReviewsId) {
      heading.current?.focus({ preventScroll: true });
      heading.current?.scrollIntoView?.({ block: 'start' });
    }
  }, [hash]);
  if (!products.length) return null;
  const selected = products.find((item) => item.productId === productId) ?? products[0];
  return (
    <section className="order-reviews no-print" aria-labelledby={orderReviewsId}>
      <h2 ref={heading} id={orderReviewsId} tabIndex={-1}>
        Đánh giá sản phẩm
      </h2>
      {products.length > 1 && <p className="subtle">Chọn sản phẩm trong đơn để đánh giá.</p>}
      <div className="order-review-layout">
        <div className="order-review-products">
          {products.map((item) =>
            products.length === 1 ? (
              <div className="order-review-product" key={item.productId}>
                <OrderItemPhoto item={item} />
                <strong>{item.productName}</strong>
              </div>
            ) : (
              <button
                type="button"
                className="order-review-product"
                key={item.productId}
                aria-label={item.productName}
                aria-pressed={selected.productId === item.productId}
                onClick={() => setProductId(item.productId)}
              >
                <OrderItemPhoto item={item} />
                <strong>{item.productName}</strong>
              </button>
            ),
          )}
        </div>
        <ReviewPanel key={selected.productId} productId={selected.productId} />
      </div>
    </section>
  );
}
