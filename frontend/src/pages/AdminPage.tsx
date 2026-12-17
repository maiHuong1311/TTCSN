import { couponKeys } from '../hooks/useCoupons';
import { display } from '../lib/labels';
import { productImageUrl } from '../lib/images';
import { ImagePicker } from '../components/catalog/ImagePicker';
import { useRef, useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import * as api from '../api/admin';
import {
  adminKeys,
  useAdminProducts,
  useAdminOrders,
  useReport,
  useCoupons,
  useUsers,
  useBehavior,
} from '../hooks/useAdmin';
import { catalogKeys, useCategories } from '../hooks/useCatalog';
import { shopKeys } from '../hooks/useShop';
import { useAuthStore } from '../stores/authStore';
import { useUIStore } from '../stores/uiStore';
import type { Product, Category, Coupon, Order } from '../types/domain';
import { Button } from '../components/ui/Button';
import { Dialog } from '../components/ui/Dialog';
import { Badge } from '../components/ui/Badge';
import { ErrorMessage, Loading } from '../components/ui/Feedback';
import { OrderDetails } from '../components/orders/OrderDetails';
import { form, str, numberOrNull, money, date } from '../lib/format';
const tabs = [
  'Tổng quan',
  'Sản phẩm',
  'Danh mục',
  'Đơn hàng',
  'Mã giảm giá',
  'Khách hàng',
] as const;
export function AdminPage() {
  const [tab, setTab] = useState<(typeof tabs)[number]>('Tổng quan');
  return (
    <section className="section admin-page">
      <div className="eyebrow">FORME / TRANG QUẢN TRỊ</div>
      <div className="section-head">
        <h1>Quản lý cửa hàng.</h1>
        <Badge>Quản trị viên</Badge>
      </div>
      <div className="admin-tabs" role="tablist">
        {tabs.map((t) => (
          <button
            role="tab"
            aria-selected={tab === t}
            className={tab === t ? 'active' : ''}
            key={t}
            onClick={() => setTab(t)}
          >
            {t}
          </button>
        ))}
      </div>
      {tab === 'Tổng quan' ? (
        <Overview />
      ) : tab === 'Sản phẩm' ? (
        <Products />
      ) : tab === 'Danh mục' ? (
        <Categories />
      ) : tab === 'Đơn hàng' ? (
        <Orders />
      ) : tab === 'Mã giảm giá' ? (
        <Coupons />
      ) : (
        <Customers />
      )}
    </section>
  );
}
function useRefresh() {
  const qc = useQueryClient();
  const notify = useUIStore((s) => s.notify);
  return () => {
    qc.invalidateQueries({ queryKey: couponKeys.all });
    qc.invalidateQueries({ queryKey: adminKeys.all });
    qc.invalidateQueries({ queryKey: catalogKeys.all });
    qc.invalidateQueries({ queryKey: shopKeys.all });
    notify('Đã lưu thay đổi.');
  };
}
function Overview() {
  const report = useReport();
  const behavior = useBehavior();
  if (report.isPending) return <Loading />;
  if (report.isError) return <ErrorMessage error={report.error} />;
  return (
    <>
      <div className="metric-grid">
        <div className="panel">
          <small>DOANH THU ĐƠN ĐÃ GIAO</small>
          <strong>{money(report.data.revenue)}</strong>
          <p>Đã tính phí vận chuyển và giảm giá</p>
          <small>Số liệu local bao gồm cả đơn thanh toán giả lập.</small>
        </div>
        <div className="panel">
          <small>ĐƠN ĐÃ BÁN</small>
          <strong>{report.data.deliveredOrders}</strong>
          <p>Đã giao trên tổng số {report.data.orders} đơn</p>
        </div>
        <div className="panel">
          <small>ĐƠN CHỜ XÁC NHẬN</small>
          <strong>{report.data.pendingOrders}</strong>
          <p>Đơn hàng cần được xử lý</p>
        </div>
      </div>
      <div className="account-layout">
        <div className="panel">
          <h2>Sản phẩm bán chạy.</h2>
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Sản phẩm</th>
                  <th>Số lượng đã giao</th>
                  <th>Doanh thu sản phẩm</th>
                </tr>
              </thead>
              <tbody>
                {report.data.bestSellers.map((s) => (
                  <tr key={s.productId}>
                    <td>{s.productName}</td>
                    <td>{s.quantity}</td>
                    <td>{money(s.revenue)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {!report.data.bestSellers.length && (
            <p className="subtle">Thống kê bán chạy sẽ hiển thị khi có đơn hàng đã giao.</p>
          )}
        </div>
        <div className="panel">
          <h2>Sản phẩm được quan tâm.</h2>
          <p className="subtle">
            Thống kê lượt xem từ khách hàng đã đăng nhập và đồng ý ghi nhận lịch sử tương tác.
          </p>
          <ErrorMessage error={behavior.error} />
          {behavior.isPending && <Loading />}
          {behavior.data?.map((b) => (
            <div className="summary-row" key={b.productId}>
              <span>{b.productName}</span>
              <strong>{b.views} lượt xem</strong>
            </div>
          ))}
          {behavior.data?.length === 0 && (
            <p className="subtle">
              Chưa có lượt xem. Số liệu sẽ xuất hiện khi khách hàng xem sản phẩm và bật tùy chọn ghi
              nhận trên trang sản phẩm hoặc trong hồ sơ.
            </p>
          )}
        </div>
      </div>
    </>
  );
}
function Products() {
  const [page, setPage] = useState(0);
  const [query, setQuery] = useState('');
  const q = useAdminProducts(page, query);
  const [edit, setEdit] = useState<Product | 'new' | null>(null);
  const refresh = useRefresh();
  const deactivate = useMutation({ mutationFn: api.deleteProduct, onSuccess: refresh });
  return (
    <>
      <div className="section-head">
        <h2>Danh sách sản phẩm.</h2>
        <Button onClick={() => setEdit('new')}>+ Thêm sản phẩm</Button>
      </div>
      <form
        className="admin-search"
        role="search"
        aria-label="Tìm kiếm sản phẩm"
        onSubmit={(event) => {
          setQuery(str(form(event), 'query').trim());
          setPage(0);
        }}
        onReset={() => {
          setQuery('');
          setPage(0);
        }}
      >
        <input
          type="search"
          name="query"
          aria-label="Tìm theo tên sản phẩm"
          placeholder="Tìm theo tên sản phẩm"
          maxLength={255}
        />
        <Button type="submit">Tìm kiếm</Button>
        {query && (
          <Button type="reset" className="outline">Xóa bộ lọc</Button>
        )}
      </form>
      <ErrorMessage error={q.error || deactivate.error} />
      {q.isPending ? (
        <Loading />
      ) : (
        <>
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Sản phẩm</th>
                  <th>Giá bán</th>
                  <th>Tồn kho</th>
                  <th>Trạng thái</th>
                  <th>Thao tác</th>
                </tr>
              </thead>
              <tbody>
                {q.data?.content.map((p) => (
                  <tr key={p.productId}>
                    <td>
                      <div className="table-product">
                        <img src={productImageUrl(p.images[0]?.imageUrl, p.productId)} alt="" />
                        <span>
                          <strong>{p.productName}</strong>
                          <small>
                            {p.brand} · {p.variants.length} biến thể
                          </small>
                        </span>
                      </div>
                    </td>
                    <td>{money(p.salePrice ?? p.price)}</td>
                    <td>{p.variants.reduce((n, v) => n + v.stockQuantity, 0)}</td>
                    <td>
                      <Badge>{p.status}</Badge>
                    </td>
                    <td>
                      <div className="row">
                        <button className="text-button" onClick={() => setEdit(p)}>
                          Chỉnh sửa
                        </button>
                        <button
                          className="text-button danger"
                          disabled={deactivate.isPending || p.status === 'Inactive'}
                          onClick={() => deactivate.mutate(p.productId)}
                        >
                          Ngừng bán
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {q.data?.content.length === 0 && (
            <p className="subtle" role="status">
              {query ? 'Không tìm thấy sản phẩm phù hợp.' : 'Chưa có sản phẩm.'}
            </p>
          )}
          <div className="pagination">
            <button disabled={page === 0} onClick={() => setPage(page - 1)}>
              ← Trước
            </button>
            <span>Trang {page + 1}</span>
            <button
              disabled={!q.data || page + 1 >= q.data.totalPages}
              onClick={() => setPage(page + 1)}
            >
              Sau →
            </button>
          </div>
        </>
      )}
      {edit && (
        <Dialog
          title={edit === 'new' ? 'Thêm sản phẩm' : 'Chỉnh sửa sản phẩm'}
          className="product-editor-dialog"
          onClose={() => setEdit(null)}
        >
          <ProductForm
            product={edit === 'new' ? undefined : edit}
            onCancel={() => setEdit(null)}
            onSaved={() => {
              setEdit(null);
              refresh();
            }}
          />
        </Dialog>
      )}
    </>
  );
}
function ProductForm({
  product: p,
  onCancel,
  onSaved,
}: {
  product?: Product;
  onCancel: () => void;
  onSaved: () => void;
}) {
  const categories = useCategories();
  const [images, setImages] = useState<string[]>(p?.images.map((i) => i.imageUrl) || []);
  const [uploads, setUploads] = useState(0);
  const uploadBusy = (busy: boolean) => setUploads((n) => n + (busy ? 1 : -1));
  const nextRowId = useRef(p?.variants.length ?? 1);
  const [variants, setVariants] = useState(
    (p?.variants ?? [{ size: '', color: '', stockQuantity: 0, sku: '', imageUrl: null }])
      .map((v, rowId) => ({ ...v, rowId, variantId: 'variantId' in v ? v.variantId : undefined })),
  );
  const save = useMutation({
    mutationFn: (f: FormData) =>
      api.saveProduct(
        {
          categoryId: Number(f.get('categoryId')),
          productName: str(f, 'productName'),
          description: str(f, 'description'),
          brand: str(f, 'brand'),
          material: str(f, 'material'),
          sizeChartCode: str(f, 'sizeChartCode') || null,
          gender: p?.gender || 'Female',
          price: Number(f.get('price')),
          salePrice: numberOrNull(f, 'salePrice'),
          status: str(f, 'status'),
          variants: variants.map(({ variantId, size, color, stockQuantity, sku, imageUrl }) => ({
            variantId,
            size,
            color,
            stockQuantity,
            sku,
            imageUrl: imageUrl?.trim() || null,
          })),
          images,
        },
        p?.productId,
      ),
    onSuccess: onSaved,
  });
  function variant(index: number, key: string, value: string | number) {
    setVariants((v) => v.map((x, i) => (i === index ? { ...x, [key]: value } : x)));
  }
  return (
    <form
      className="product-editor"
      onSubmit={(e) => {
        const data = form(e);
        if (!uploads && !save.isPending) save.mutate(data);
      }}
    >
      <div className="product-editor-body">
        <fieldset className="product-form-fields" disabled={uploads > 0 || save.isPending}>
          <div className="product-editor-overview">
            <section className="product-editor-section" aria-labelledby="product-info-heading">
              <h3 id="product-info-heading">Thông tin sản phẩm</h3>
              <div className="form-grid">
                <label className="product-editor-wide">
                  Tên sản phẩm
                  <input name="productName" defaultValue={p?.productName} required maxLength={255} />
                </label>
                <label>
                  Danh mục
                  <select name="categoryId" defaultValue={p?.categoryId} required>
                    <option value="">Chọn danh mục</option>
                    {categories.data?.map((c) => (
                      <option key={c.categoryId} value={c.categoryId}>
                        {c.categoryName}
                      </option>
                    ))}
                  </select>
                </label>
                <label>
                  Bảng size
                  <select name="sizeChartCode" defaultValue={p?.sizeChartCode || ''}>
                    <option value="">Không áp dụng</option>
                    <option value="SIZE_AO_NU">Áo nữ</option>
                    <option value="SIZE_QUAN_NU">Quần nữ</option>
                    <option value="SIZE_CHAN_VAY">Chân váy</option>
                    <option value="SIZE_DAM">Váy liền / đầm</option>
                  </select>
                </label>
                <label>
                  Thương hiệu
                  <input name="brand" defaultValue={p?.brand || 'FORME'} maxLength={100} />
                </label>
                <label>
                  Chất liệu
                  <input name="material" defaultValue={p?.material} maxLength={100} />
                </label>
                <label className="product-editor-wide">
                  Mô tả
                  <textarea name="description" defaultValue={p?.description} maxLength={20000} />
                </label>
              </div>
            </section>
            <div className="product-editor-side">
              <section className="product-editor-section" aria-labelledby="product-pricing-heading">
                <h3 id="product-pricing-heading">Giá và trạng thái</h3>
                <div className="form-grid">
                  <label>
                    Giá gốc (VNĐ)
                    <input
                      name="price"
                      type="number"
                      min="0.01"
                      max="9999999999.99"
                      step="0.01"
                      required
                      defaultValue={p?.price}
                    />
                  </label>
                  <label>
                    Giá khuyến mãi (VNĐ)
                    <input
                      name="salePrice"
                      type="number"
                      min="0"
                      step="0.01"
                      defaultValue={p?.salePrice ?? ''}
                      placeholder="Không bắt buộc"
                    />
                  </label>
                  <label className="product-editor-wide">
                    Trạng thái
                    <select name="status" defaultValue={p?.status || 'Active'}>
                      <option value="Active">Đang bán</option>
                      <option value="Inactive">Ngừng bán</option>
                    </select>
                  </label>
                </div>
              </section>
              <section className="product-editor-section product-editor-gallery" aria-label="Ảnh sản phẩm">
                <ImagePicker
                  label="Ảnh sản phẩm"
                  images={images}
                  onChange={setImages}
                  multiple
                  onBusyChange={uploadBusy}
                />
              </section>
            </div>
          </div>
          <section className="product-editor-section" aria-labelledby="product-variants-heading">
            <div className="product-variants-heading">
              <h3 id="product-variants-heading">Biến thể và tồn kho</h3>
              <button
                type="button"
                className="text-button"
                onClick={() => {
                  const rowId = nextRowId.current++;
                  setVariants((v) => [
                    ...v,
                    { rowId, variantId: undefined, size: '', color: '', stockQuantity: 0, sku: '', imageUrl: null },
                  ]);
                }}
              >
                + Thêm biến thể
              </button>
            </div>
            <p className="subtle">Để trống kích cỡ cho Freesize. Tồn kho 0 nghĩa là hết hàng.</p>
            <div className="product-variant-list">
              {variants.map((v, n) => (
                <div className="product-variant-card" key={v.rowId}>
                  <div className="form-grid product-variant-fields">
                    <label>
                      Màu sắc
                      <input
                        aria-label={'Màu sắc ' + (n + 1)}
                        value={v.color}
                        onChange={(e) => variant(n, 'color', e.target.value)}
                        placeholder="Ví dụ: Đen"
                        required
                        maxLength={50}
                      />
                    </label>
                    <label>
                      Kích cỡ
                      <input
                        aria-label={'Kích cỡ ' + (n + 1)}
                        value={v.size}
                        onChange={(e) => variant(n, 'size', e.target.value)}
                        placeholder="Freesize"
                        maxLength={10}
                      />
                    </label>
                    <label>
                      Tồn kho
                      <input
                        aria-label={'Tồn kho ' + (n + 1)}
                        type="number"
                        min={0}
                        value={v.stockQuantity}
                        onChange={(e) => variant(n, 'stockQuantity', Number(e.target.value))}
                        required
                      />
                    </label>
                    <label>
                      SKU
                      <input
                        aria-label={'SKU ' + (n + 1)}
                        value={v.sku}
                        onChange={(e) => variant(n, 'sku', e.target.value)}
                        required
                        maxLength={100}
                      />
                    </label>
                  </div>
                  <div className="product-variant-options">
                    <details>
                      <summary>{v.imageUrl ? 'Xem ảnh theo màu' : 'Thêm ảnh theo màu'}</summary>
                      <ImagePicker
                        label={'Ảnh biến thể ' + (n + 1)}
                        images={v.imageUrl ? [v.imageUrl] : []}
                        onBusyChange={uploadBusy}
                        onChange={(urls) =>
                          setVariants((all) =>
                            all.map((item, i) =>
                              i === n ||
                              (v.color.trim() &&
                                item.color.trim().toLowerCase() === v.color.trim().toLowerCase())
                                ? { ...item, imageUrl: urls[0] || null }
                                : item,
                            ),
                          )
                        }
                      />
                    </details>
                    {!v.variantId && variants.length > 1 && (
                      <button
                        type="button"
                        className="text-button danger"
                        aria-label={'Xóa biến thể ' + (n + 1)}
                        onClick={() => setVariants((all) => all.filter((_, i) => i !== n))}
                      >
                        Xóa biến thể
                      </button>
                    )}
                  </div>
                </div>
              ))}
            </div>
          </section>
        </fieldset>
      </div>
      <div className="product-form-footer">
        <ErrorMessage error={save.error || categories.error} />
        <div className="product-form-actions">
          <Button type="button" className="outline" disabled={save.isPending} onClick={onCancel}>
            Hủy
          </Button>
          <Button disabled={save.isPending || uploads > 0}>
            {uploads > 0 ? 'Đang tải ảnh…' : save.isPending ? 'Đang lưu…' : 'Lưu sản phẩm'}
          </Button>
        </div>
      </div>
    </form>
  );
}
function Categories() {
  const q = useCategories();
  const [edit, setEdit] = useState<Category | 'new' | null>(null);
  const refresh = useRefresh();
  const remove = useMutation({ mutationFn: api.deleteCategory, onSuccess: refresh });
  return (
    <>
      <div className="section-head">
        <h2>Quản lý danh mục.</h2>
        <Button onClick={() => setEdit('new')}>+ Thêm danh mục</Button>
      </div>
      <ErrorMessage error={q.error || remove.error} />
      <div className="table-wrap">
        <table>
          <thead>
            <tr>
              <th>Danh mục</th>
              <th>Danh mục cha</th>
              <th>Mô tả</th>
              <th>Thao tác</th>
            </tr>
          </thead>
          <tbody>
            {q.data?.map((c) => (
              <tr key={c.categoryId}>
                <td>{c.categoryName}</td>
                <td>{q.data.find((x) => x.categoryId === c.parentId)?.categoryName || '—'}</td>
                <td>{c.description}</td>
                <td>
                  <div className="row">
                    <button className="text-button" onClick={() => setEdit(c)}>
                      Chỉnh sửa
                    </button>
                    <button
                      className="text-button danger"
                      disabled={remove.isPending}
                      onClick={() => remove.mutate(c.categoryId)}
                    >
                      Xóa
                    </button>
                  </div>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {edit && (
        <Dialog title="Thông tin danh mục" onClose={() => setEdit(null)}>
          <CategoryForm
            category={edit === 'new' ? undefined : edit}
            categories={q.data || []}
            onSaved={() => {
              setEdit(null);
              refresh();
            }}
          />
        </Dialog>
      )}
    </>
  );
}
function CategoryForm({
  category: c,
  categories,
  onSaved,
}: {
  category?: Category;
  categories: Category[];
  onSaved: () => void;
}) {
  const save = useMutation({
    mutationFn: (f: FormData) =>
      api.saveCategory(
        {
          categoryName: str(f, 'categoryName'),
          parentId: numberOrNull(f, 'parentId'),
          description: str(f, 'description'),
        },
        c?.categoryId,
      ),
    onSuccess: onSaved,
  });
  return (
    <form onSubmit={(e) => save.mutate(form(e))}>
      <label>
        Tên danh mục
        <input name="categoryName" defaultValue={c?.categoryName} required maxLength={100} />
      </label>
      <label>
        Danh mục cha
        <select name="parentId" defaultValue={c?.parentId ?? ''}>
          <option value="">Không có danh mục cha</option>
          {categories
            .filter((x) => x.categoryId !== c?.categoryId)
            .map((x) => (
              <option key={x.categoryId} value={x.categoryId}>
                {x.categoryName}
              </option>
            ))}
        </select>
      </label>
      <label>
        Mô tả
        <textarea name="description" defaultValue={c?.description} maxLength={5000} />
      </label>
      <ErrorMessage error={save.error} />
      <Button disabled={save.isPending}>Lưu danh mục</Button>
    </form>
  );
}
function Orders() {
  const q = useAdminOrders();
  const [edit, setEdit] = useState<Order | null>(null);
  return (
    <>
      <h2>Quản lý và theo dõi đơn hàng.</h2>
      <ErrorMessage error={q.error} />
      {q.isPending ? (
        <Loading />
      ) : (
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Đơn hàng</th>
                <th>Khách hàng</th>
                <th>Ngày đặt</th>
                <th>Tổng cộng</th>
                <th>Trạng thái</th>
                <th>Thanh toán</th>
                <th />
              </tr>
            </thead>
            <tbody>
              {q.data?.map((o) => (
                <tr key={o.orderId}>
                  <td>#{o.orderId}</td>
                  <td>{o.receiverName}</td>
                  <td>{date(o.createdAt)}</td>
                  <td>{money(o.totalAmount)}</td>
                  <td>
                    <Badge>{o.orderStatus}</Badge>
                  </td>
                  <td>
                    {display(o.payment.paymentMethod)} / {display(o.payment.paymentStatus)}
                  </td>
                  <td>
                    <button className="text-button" onClick={() => setEdit(o)}>
                      Xử lý ↗
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {edit && (
        <Dialog title={'Xử lý đơn hàng #' + edit.orderId} onClose={() => setEdit(null)}>
          <ManageOrder order={q.data?.find((o) => o.orderId === edit.orderId) || edit} />
        </Dialog>
      )}
    </>
  );
}
function ManageOrder({ order: o }: { order: Order }) {
  const refresh = useRefresh();
  const status = useMutation({
    mutationFn: (s: string) => api.updateOrderStatus(o.orderId, s),
    onSuccess: refresh,
  });
  const payment = useMutation({
    mutationFn: (f: FormData) => api.confirmPayment(o.orderId, str(f, 'transactionId')),
    onSuccess: refresh,
  });
  const allowed: Record<string, string[]> = {
    Pending: ['Confirmed', 'Cancelled'],
    Confirmed: ['Shipping', 'Cancelled'],
    Shipping: ['Delivered'],
  };
  return (
    <>
      <OrderDetails order={o} productLinks={false} />
      <div className="row no-print">
        {allowed[o.orderStatus]?.map((s) => (
          <button
            key={display(s)}
            className="button outline"
            disabled={status.isPending}
            onClick={() => {
              if (
                s !== 'Cancelled' ||
                window.confirm('Bạn muốn hủy đơn hàng này và hoàn lại tồn kho?')
              )
                status.mutate(s);
            }}
          >
            Chuyển sang {display(s)}
          </button>
        ))}
        <button className="text-button" onClick={() => window.print()}>
          In hóa đơn
        </button>
      </div>
      <ErrorMessage error={status.error} />
      {o.payment.paymentStatus === 'Pending' &&
        o.payment.paymentMethod !== 'COD' &&
        o.payment.paymentMethod !== 'DemoQR' &&
        o.orderStatus !== 'Cancelled' && (
          <form className="no-print" onSubmit={(e) => payment.mutate(form(e))}>
            <h3>Xác nhận khoản thanh toán đã nhận</h3>
            <p className="subtle">Vui lòng đối soát khoản tiền thực nhận trước khi xác nhận.</p>
            <label>
              Mã giao dịch
              <input name="transactionId" required maxLength={255} />
            </label>
            <ErrorMessage error={payment.error} />
            <Button disabled={payment.isPending}>Xác nhận đã nhận thanh toán</Button>
          </form>
        )}
    </>
  );
}
function Coupons() {
  const q = useCoupons();
  const [edit, setEdit] = useState<Coupon | 'new' | null>(null);
  const refresh = useRefresh();
  return (
    <>
      <div className="section-head">
        <h2>Ưu đãi dành cho khách hàng.</h2>
        <Button onClick={() => setEdit('new')}>+ Thêm mã giảm giá</Button>
      </div>
      <ErrorMessage error={q.error} />
      <div className="table-wrap">
        <table>
          <thead>
            <tr>
              <th>Mã</th>
              <th>Giảm giá</th>
              <th>Đơn tối thiểu</th>
              <th>Giới hạn</th>
              <th>Hết hạn</th>
              <th />
            </tr>
          </thead>
          <tbody>
            {q.data?.map((c) => (
              <tr key={c.couponId}>
                <td>
                  <strong>{c.couponCode}</strong>
                </td>
                <td>
                  {c.discountType === 'Percentage' ? c.discountValue + '%' : money(c.discountValue)}
                </td>
                <td>{money(c.minOrderValue)}</td>
                <td>{c.usageLimit}</td>
                <td>{date(c.endDate)}</td>
                <td>
                  <button className="text-button" onClick={() => setEdit(c)}>
                    Chỉnh sửa
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {edit && (
        <Dialog title="Thông tin mã giảm giá" onClose={() => setEdit(null)}>
          <CouponForm
            coupon={edit === 'new' ? undefined : edit}
            onSaved={() => {
              setEdit(null);
              refresh();
            }}
          />
        </Dialog>
      )}
    </>
  );
}
function CouponForm({ coupon: c, onSaved }: { coupon?: Coupon; onSaved: () => void }) {
  const local = (v: string) => {
    const d = new Date(v);
    return new Date(d.getTime() - d.getTimezoneOffset() * 60000).toISOString().slice(0, 16);
  };
  const save = useMutation({
    mutationFn: (f: FormData) =>
      api.saveCoupon(
        {
          couponCode: str(f, 'couponCode'),
          discountType: str(f, 'discountType'),
          discountValue: Number(f.get('discountValue')),
          minOrderValue: Number(f.get('minOrderValue')),
          usageLimit: Number(f.get('usageLimit')),
          startDate: new Date(str(f, 'startDate')).toISOString(),
          endDate: new Date(str(f, 'endDate')).toISOString(),
        },
        c?.couponId,
      ),
    onSuccess: onSaved,
  });
  return (
    <form onSubmit={(e) => save.mutate(form(e))}>
      <label>
        Mã giảm giá
        <input
          name="couponCode"
          required
          pattern="[A-Za-z0-9_-]{2,50}"
          defaultValue={c?.couponCode}
        />
      </label>
      <div className="form-grid">
        <label>
          Loại giảm giá
          <select name="discountType" defaultValue={c?.discountType || 'Percentage'}>
            <option value="Percentage">Theo phần trăm</option>
            <option value="Fixed">Số tiền cố định</option>
          </select>
        </label>
        <label>
          Giá trị
          <input
            name="discountValue"
            type="number"
            step="0.01"
            min="0.01"
            required
            defaultValue={c?.discountValue}
          />
        </label>
        <label>
          Đơn hàng tối thiểu (VNĐ)
          <input
            name="minOrderValue"
            type="number"
            min={0}
            step="0.01"
            required
            defaultValue={c?.minOrderValue ?? 0}
          />
        </label>
        <label>
          Số lượt sử dụng tối đa
          <input
            name="usageLimit"
            type="number"
            min={0}
            required
            defaultValue={c?.usageLimit ?? 100}
          />
        </label>
        <label>
          Ngày bắt đầu
          <input
            type="datetime-local"
            name="startDate"
            required
            defaultValue={c ? local(c.startDate) : undefined}
          />
        </label>
        <label>
          Ngày kết thúc
          <input
            type="datetime-local"
            name="endDate"
            required
            defaultValue={c ? local(c.endDate) : undefined}
          />
        </label>
      </div>
      <ErrorMessage error={save.error} />
      <Button disabled={save.isPending}>Lưu mã giảm giá</Button>
    </form>
  );
}
function normalizeCustomerName(name: string) {
  return name.toLowerCase().normalize('NFD').replace(/\p{M}/gu, '').replace(/đ/g, 'd');
}

function normalizePhone(phone: string) {
  return phone.replace(/[\s().-]/g, '').replace(/^\+84/, '0');
}

function Customers() {
  const q = useUsers();
  const [search, setSearch] = useState('');
  const query = search.trim().toLowerCase();
  const nameQuery = normalizeCustomerName(query);
  const phoneQuery = /\d/.test(query) && /^\+?[\d\s().-]+$/.test(query) ? normalizePhone(query) : '';
  const customers = query
    ? q.data?.filter((u) =>
        (nameQuery && normalizeCustomerName(u.fullName).includes(nameQuery)) ||
        u.email.toLowerCase().includes(query) ||
        (phoneQuery && u.phoneNumber && normalizePhone(u.phoneNumber).includes(phoneQuery)),
      )
    : q.data;
  const actor = useAuthStore((s) => s.user?.userId);
  const refresh = useRefresh();
  const update = useMutation({
    mutationFn: ({ id, status }: { id: number; status: string }) =>
      api.updateUserStatus(id, status),
    onSuccess: refresh,
  });
  return (
    <>
      <h2>Quản lý khách hàng.</h2>
      <div className="admin-search" role="search" aria-label="Tìm kiếm khách hàng">
        <input
          type="search"
          aria-label="Họ tên, email hoặc số điện thoại"
          placeholder="Tìm theo họ tên, email hoặc số điện thoại"
          value={search}
          onChange={(event) => setSearch(event.target.value)}
        />
      </div>
      <ErrorMessage error={q.error || update.error} />
      {q.isPending && <Loading />}
      <div className="table-wrap">
        <table>
          <thead>
            <tr>
              <th>Họ và tên</th>
              <th>Thông tin liên hệ</th>
              <th>Vai trò</th>
              <th>Trạng thái</th>
              <th />
            </tr>
          </thead>
          <tbody>
            {customers?.map((u) => (
              <tr key={u.userId}>
                <td>
                  {u.fullName}
                  <small>@{u.username}</small>
                </td>
                <td>
                  {u.email}
                  <small>{u.phoneNumber}</small>
                </td>
                <td>{display(u.role)}</td>
                <td>
                  <Badge>{u.status}</Badge>
                </td>
                <td>
                  <button
                    className="text-button"
                    disabled={actor === u.userId || update.isPending}
                    onClick={() =>
                      update.mutate({
                        id: u.userId,
                        status: u.status === 'Active' ? 'Blocked' : 'Active',
                      })
                    }
                  >
                    {u.status === 'Active' ? 'Khóa tài khoản' : 'Mở khóa'}
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {customers?.length === 0 && (
        <p className="subtle" role="status">
          {query ? 'Không tìm thấy khách hàng phù hợp.' : 'Chưa có khách hàng.'}
        </p>
      )}
    </>
  );
}
