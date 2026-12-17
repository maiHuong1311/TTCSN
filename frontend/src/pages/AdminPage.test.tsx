import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { expect, it, vi } from 'vitest';
import * as api from '../api/admin';
import { AdminPage } from './AdminPage';
import { colorProduct } from '../test/catalogFixture';
import type { ReactNode } from 'react';

const useAdminProducts = vi.hoisted(() => vi.fn((page: number, query: string) => ({
  data: { content: page === 0 && query === 'Áo mẫu' ? [colorProduct] : [], totalPages: query ? 1 : 2 },
})));

vi.mock('../components/ui/Dialog', () => ({
  Dialog: ({ children }: { children: ReactNode }) => <div role="dialog">{children}</div>,
}));

vi.mock('../hooks/useAdmin', async (original) => ({
  ...(await original<typeof import('../hooks/useAdmin')>()),
  useReport: () => ({ data: { revenue: 0, orders: 0, deliveredOrders: 0, pendingOrders: 0, bestSellers: [] } }),
  useBehavior: () => ({ data: [] }),
  useAdminProducts,
  useUsers: () => ({ data: [
    { userId: 1, fullName: 'Nguyễn Thu Hà', username: 'thuha', email: 'ha@example.test', phoneNumber: '+84987654321', role: 'Customer', status: 'Active' },
    { userId: 2, fullName: 'Lê Bình', username: 'lebinh', email: 'binh@example.test', phoneNumber: null, role: 'Customer', status: 'Active' },
  ] }),
}));
vi.mock('../hooks/useCatalog', async (original) => ({
  ...(await original<typeof import('../hooks/useCatalog')>()),
  useCategories: () => ({ data: [{ categoryId: 1, categoryName: 'Áo nữ' }] }),
}));

it('searches all products from the first page and clears the submitted filter', async () => {
  render(<QueryClientProvider client={new QueryClient()}><AdminPage /></QueryClientProvider>);
  const user = userEvent.setup();
  await user.click(screen.getByRole('tab', { name: 'Sản phẩm' }));
  await user.click(screen.getByRole('button', { name: 'Sau →' }));
  expect(useAdminProducts).toHaveBeenLastCalledWith(1, '');
  const search = screen.getByRole('searchbox', { name: 'Tìm theo tên sản phẩm' });
  await user.type(search, '  Áo mẫu  {Enter}');
  expect(useAdminProducts).toHaveBeenLastCalledWith(0, 'Áo mẫu');
  expect(screen.getByText(colorProduct.productName)).toBeInTheDocument();
  await user.click(screen.getByRole('button', { name: 'Xóa bộ lọc' }));
  expect(search).toHaveValue('');
  expect(useAdminProducts).toHaveBeenLastCalledWith(0, '');
});

it('filters customers by formatted phone number, case-insensitive email, or name without accents', async () => {
  render(<QueryClientProvider client={new QueryClient()}><AdminPage /></QueryClientProvider>);
  const user = userEvent.setup();
  await user.click(screen.getByRole('tab', { name: 'Khách hàng' }));
  const search = screen.getByRole('searchbox', { name: 'Họ tên, email hoặc số điện thoại' });
  for (const query of ['0987 654 321', 'HA@EXAMPLE', 'nguyen thu ha']) {
    await user.clear(search);
    await user.type(search, query);
    expect(screen.getByText('Nguyễn Thu Hà')).toBeInTheDocument();
    expect(screen.queryByText('Lê Bình')).not.toBeInTheDocument();
  }
  await user.clear(search);
  await user.type(search, 'không khớp');
  expect(screen.getByText('Không tìm thấy khách hàng phù hợp.')).toBeInTheDocument();
});

it('saves uploaded gallery and color photos without asking for image links', async () => {
  const imageUrl = '/api/images/00000000-0000-0000-0000-000000000000.png';
  vi.spyOn(api, 'uploadProductImage').mockResolvedValue({ imageUrl });
  const save = vi.spyOn(api, 'saveProduct').mockResolvedValue(colorProduct);
  render(<QueryClientProvider client={new QueryClient()}><AdminPage /></QueryClientProvider>);
  const user = userEvent.setup();
  await user.click(screen.getByRole('tab', { name: 'Sản phẩm' }));
  await user.click(screen.getByRole('button', { name: '+ Thêm sản phẩm' }));
  expect(screen.queryByLabelText('Đối tượng')).not.toBeInTheDocument();
  await user.type(screen.getByLabelText('Tên sản phẩm'), 'Áo mới');
  await user.selectOptions(screen.getByLabelText('Danh mục'), '1');
  await user.type(screen.getByLabelText('Giá gốc (VNĐ)'), '150000');
  await user.type(screen.getByLabelText('Màu sắc 1'), 'Đen');
  await user.type(screen.getByLabelText('SKU 1'), 'UPLOAD-TEST');
  const file = new File(['png'], 'photo.png', { type: 'image/png' });
  await user.upload(screen.getByLabelText('Ảnh sản phẩm', { selector: 'input' }), file);
  await screen.findByAltText('Ảnh sản phẩm 1');
  await user.click(screen.getByText('Thêm ảnh theo màu'));
  await user.upload(screen.getByLabelText('Ảnh biến thể 1'), file);
  await screen.findByAltText('Ảnh biến thể 1 1');
  expect(screen.queryByPlaceholderText(/https:/)).not.toBeInTheDocument();
  await user.click(screen.getByRole('button', { name: 'Lưu sản phẩm' }));
  await waitFor(() => expect(save).toHaveBeenCalledWith(expect.objectContaining({
    gender: 'Female', images: [imageUrl], variants: [expect.objectContaining({ imageUrl, size: '' })],
  }), undefined));
});
