import { Link, useParams } from 'react-router-dom';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useOrders, useOrder, shopKeys } from '../hooks/useShop';
import { cancelOrder } from '../api/shop';
import { ErrorMessage, Loading, Empty } from '../components/ui/Feedback';
import { OrderDetails } from '../components/orders/OrderDetails';
import { OrderItemSummary } from '../components/orders/OrderItemSummary';
import { OrderReviews, orderReviewsId } from '../components/orders/OrderReviews';
import { DemoPaymentQr } from '../components/orders/DemoPaymentQr';
import { Badge } from '../components/ui/Badge';
import { money, date } from '../lib/format';
export function OrdersPage() {
  const q = useOrders();
  return (
    <section className="section customer-orders">
      <h1>Đơn hàng của bạn</h1>
      {q.isPending ? (
        <Loading />
      ) : q.isError ? (
        <ErrorMessage error={q.error} />
      ) : !q.data.length ? (
        <Empty title="Hành trình mua sắm bắt đầu từ đây.">
          <Link className="button" to="/shop">
            Khám phá sản phẩm đầu tiên ↗
          </Link>
        </Empty>
      ) : (
        <div className="order-list">
          {q.data.map((o) => (
            <article key={o.orderId} className="order-history-card">
              <div className="order-history-header">
                <div>
                  <h2>Đơn hàng #{o.orderId}</h2>
                  <small>{date(o.createdAt)}</small>
                </div>
                <Badge>{o.orderStatus}</Badge>
              </div>
              <ul className="order-history-items">
                {o.items.map((item) => (
                  <li key={item.orderItemId}>
                    <OrderItemSummary item={item} />
                  </li>
                ))}
              </ul>
              <div className="order-history-footer">
                <div className="order-history-total">
                  <small>Tổng tiền</small>
                  <strong>{money(o.totalAmount)}</strong>
                </div>
                <div className="order-history-actions">
                  <Link to={'/orders/' + o.orderId} className="button outline">
                    Xem đơn hàng
                  </Link>
                  {o.orderStatus === 'Delivered' && o.items.length > 0 && (
                    <Link to={'/orders/' + o.orderId + '#' + orderReviewsId} className="button">
                      Đánh giá
                    </Link>
                  )}
                </div>
              </div>
            </article>
          ))}
        </div>
      )}
    </section>
  );
}
export function OrderPage() {
  const id = Number(useParams().id);
  const q = useOrder(id);
  const qc = useQueryClient();
  const cancel = useMutation({
    mutationFn: () => cancelOrder(id),
    onSuccess: () => qc.invalidateQueries({ queryKey: shopKeys.orders() }),
  });
  return (
    <section className="section narrow customer-order">
      <Link className="text-button" to="/orders">
        ← Danh sách đơn hàng
      </Link>
      {q.isPending ? (
        <Loading />
      ) : q.isError ? (
        <ErrorMessage error={q.error} />
      ) : (
        <>
          <OrderDetails order={q.data} />
          {q.data.payment.paymentMethod === 'DemoQR' &&
            ['Pending', 'Failed'].includes(q.data.payment.paymentStatus) &&
            ['Pending', 'Confirmed'].includes(q.data.orderStatus) && <DemoPaymentQr orderId={id} />}
          <div className="row no-print">
            {q.data.orderStatus === 'Delivered' && q.data.items.length > 0 && (
              <Link className="button" to={'#' + orderReviewsId}>
                Đánh giá sản phẩm
              </Link>
            )}
            <button className="button outline" onClick={() => window.print()}>
              In hóa đơn
            </button>
            {q.data.orderStatus === 'Pending' && (
              <button
                className="text-button danger"
                disabled={cancel.isPending}
                onClick={() => {
                  if (
                    window.confirm(
                      'Bạn muốn hủy đơn hàng này và hoàn lại số lượng đã giữ trong kho?',
                    )
                  )
                    cancel.mutate();
                }}
              >
                Hủy đơn hàng
              </button>
            )}
          </div>
          <ErrorMessage error={cancel.error} />
          {q.data.orderStatus === 'Delivered' && q.data.items.length > 0 && (
            <OrderReviews key={id} items={q.data.items} />
          )}
        </>
      )}
    </section>
  );
}
