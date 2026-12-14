import { it, expect, vi, afterEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import * as api from '../api/shop';
import { CheckoutPage } from './CheckoutPage';
import { CartPage } from './CartPage';
import type { Cart, Order } from '../types/domain';
vi.mock('../api/coupons', () => ({ fetchAvailableCoupons: async () => [] }));
const cart: Cart = {
  cartId: 1,
  subtotal: 390000,
  items: [
    {
      cartItemId: 1,
      variantId: 1,
      productId: 1,
      productName: 'Linen shirt',
      size: 'M',
      color: 'Sand',
      quantity: 1,
      stockQuantity: 1,
      unitPrice: 390000,
      imageUrl: '/assets/photos/product-1.jpg',
    },
  ],
};
function mount(ui: React.ReactNode, path = '/') {
  return render(
    <QueryClientProvider
      client={
        new QueryClient({
          defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
        })
      }
    >
      <MemoryRouter initialEntries={[path]}>{ui}</MemoryRouter>
    </QueryClientProvider>,
  );
}
afterEach(() => vi.restoreAllMocks());
it('prevents increasing a cart item beyond available stock', async () => {
  vi.spyOn(api, 'fetchCart').mockResolvedValue(cart);
  mount(<CartPage />);
  expect(await screen.findByRole('button', { name: 'Tăng số lượng Linen shirt' })).toBeDisabled();
  expect(screen.getByRole('button', { name: 'Giảm số lượng Linen shirt' })).toBeDisabled();
});
it('blocks checkout when an applied coupon is invalid', async () => {
  vi.spyOn(api, 'fetchCart').mockResolvedValue(cart);
  vi.spyOn(api, 'fetchAddresses').mockResolvedValue([
    {
      addressId: 5,
      receiverName: 'Customer',
      phoneNumber: '0901234567',
      province: 'Ha Noi',
      detailAddress: '123 Street',
      isDefault: true,
    },
  ]);
  vi.spyOn(api, 'createQuote').mockImplementation(async (code) => {
    if (code === 'BAD') throw new Error('Coupon not found');
    return { subtotal: 390000, shippingFee: 30000, discountAmount: 0, totalAmount: 420000 };
  });
  const order = vi.spyOn(api, 'createOrder');
  mount(<CheckoutPage />);
  await waitFor(() => expect(screen.getByRole('button', { name: /Đặt hàng/ })).toBeEnabled());
  const user = userEvent.setup();
  await user.type(screen.getByLabelText('Mã giảm giá'), 'BAD');
  await user.click(screen.getByRole('button', { name: 'Áp dụng' }));
  expect(await screen.findByRole('alert')).toHaveTextContent('Không tìm thấy mã giảm giá.');
  expect(screen.getByRole('button', { name: /Đặt hàng/ })).toBeDisabled();
  expect(order).not.toHaveBeenCalled();
});

it('takes only the checked cart line into the quote and order', async () => {
  vi.spyOn(api, 'fetchCart').mockResolvedValue({
    ...cart,
    subtotal: 690000,
    items: [
      ...cart.items,
      {
        ...cart.items[0],
        cartItemId: 2,
        variantId: 2,
        productName: 'Cotton skirt',
        unitPrice: 300000,
      },
    ],
  });
  vi.spyOn(api, 'fetchAddresses').mockResolvedValue([
    {
      addressId: 5,
      receiverName: 'Customer',
      phoneNumber: '0901234567',
      province: 'Ha Noi',
      detailAddress: '123 Street',
      isDefault: true,
    },
  ]);
  const quote = vi.spyOn(api, 'createQuote').mockResolvedValue({
    subtotal: 300000,
    shippingFee: 30000,
    discountAmount: 0,
    totalAmount: 330000,
  });
  const order = vi.spyOn(api, 'createOrder').mockResolvedValue({ orderId: 20 } as Order);
  mount(
    <Routes>
      <Route path="/cart" element={<CartPage />} />
      <Route path="/checkout" element={<CheckoutPage />} />
      <Route path="/orders/20" element={<p>Order placed</p>} />
    </Routes>,
    '/cart',
  );
  const user = userEvent.setup();
  const all = await screen.findByRole('checkbox', { name: 'Chọn tất cả' });
  expect(all).toBeChecked();
  await user.click(all);
  expect(screen.getByRole('button', { name: /Tiến hành thanh toán/ })).toBeDisabled();
  await user.click(screen.getByRole('checkbox', { name: /Chọn Cotton skirt/ }));
  expect(all).toBePartiallyChecked();
  await user.click(screen.getByRole('link', { name: /Tiến hành thanh toán/ }));
  expect(await screen.findByText('Cotton skirt')).toBeInTheDocument();
  expect(screen.queryByText('Linen shirt')).not.toBeInTheDocument();
  expect(quote).toHaveBeenCalledWith('', [2]);
  const place = screen.getByRole('button', { name: /Đặt hàng/ });
  await waitFor(() => expect(place).toBeEnabled());
  await user.click(place);
  expect(await screen.findByText('Order placed')).toBeInTheDocument();
  expect(order).toHaveBeenCalledWith(expect.objectContaining({ cartItemIds: [2] }));
});
