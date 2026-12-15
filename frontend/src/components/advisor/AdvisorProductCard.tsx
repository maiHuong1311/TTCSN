import { Link } from 'react-router-dom';
import { Icon } from '../ui/Icon';
import { money } from '../../lib/format';
import { productImageUrl } from '../../lib/images';
import type { Product } from '../../types/domain';

export function AdvisorProductCard({
  product,
  onChoose,
}: {
  product: Product;
  onChoose?: () => void;
}) {
  const photo = product.images.find((image) => image.isPrimary)?.imageUrl
    || product.images[0]?.imageUrl
    || product.variants.find((variant) => variant.imageUrl)?.imageUrl;
  return (
    <li className="advisor-product">
      <Link to={`/products/${product.productId}`}>
        {photo ? (
          <img src={productImageUrl(photo, product.productId)} alt={product.productName} loading="lazy" />
        ) : (
          <span className="advisor-product-placeholder">Chưa có ảnh</span>
        )}
        <div className="advisor-product-info">
          <h3>{product.productName}</h3>
          <span>{money(product.salePrice ?? product.price)}</span>
          <span className="advisor-product-link">Xem sản phẩm <Icon name="arrow" size={14} /></span>
        </div>
      </Link>
      {onChoose && (
        <button type="button" className="text-button advisor-product-choose" onClick={onChoose}>
          Chọn {product.productName}
        </button>
      )}
    </li>
  );
}
