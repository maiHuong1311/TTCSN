import { useState } from 'react';
import { Link } from 'react-router-dom';
import type { OrderItem } from '../../types/domain';
import { productImageUrl } from '../../lib/images';
import { display } from '../../lib/labels';

export function OrderItemPhoto({ item }: { item: OrderItem }) {
  const [failed, setFailed] = useState<string>();
  const url = item.imageUrl ? productImageUrl(item.imageUrl, item.productId) : '';
  return (
    <span className="order-item-photo">
      {url && failed !== url ? (
        <img
          src={url}
          alt={item.productName + ' — ' + display(item.color)}
          loading="lazy"
          onError={() => setFailed(url)}
        />
      ) : (
        <span>Chưa có ảnh</span>
      )}
    </span>
  );
}

export function OrderItemSummary({
  item,
  productLinks = false,
}: {
  item: OrderItem;
  productLinks?: boolean;
}) {
  const content = (
    <>
      <OrderItemPhoto item={item} />
      <span className="order-item-copy">
        <strong>{item.productName}</strong>
        <small>
          {display(item.color)} · {item.size} · SL {item.quantity}
        </small>
      </span>
    </>
  );
  const path = '/products/' + item.productId + '?color=' + encodeURIComponent(item.color);
  return productLinks && item.productAvailable !== false ? (
    <Link className="order-item-summary" to={path}>
      {content}
    </Link>
  ) : (
    <div className="order-item-summary">{content}</div>
  );
}
