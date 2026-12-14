import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, useLocation } from 'react-router-dom';
import { expect, it, vi } from 'vitest';
import { ShopPage } from './ShopPage';

vi.mock('../hooks/useCatalog', () => ({
  useProducts: () => ({ data: { content: [] } }),
  useCategories: () => ({ data: [] }),
  useBrands: () => ({ data: ['FORME', 'Studio'] }),
}));

function CurrentSearch() {
  return <output aria-label="Bộ lọc trong đường dẫn">{useLocation().search}</output>;
}

it('validates price ranges and applies brand and price without dropping the other filters', async () => {
  render(
    <MemoryRouter initialEntries={['/shop?q=linen&categoryId=2&gender=Female&page=3']}>
      <ShopPage />
      <CurrentSearch />
    </MemoryRouter>,
  );
  const user = userEvent.setup();
  const currentSearch = () =>
    new URLSearchParams(screen.getByLabelText('Bộ lọc trong đường dẫn').textContent ?? '');
  expect(screen.queryByPlaceholderText('Tìm sản phẩm bạn yêu thích')).not.toBeInTheDocument();
  expect(screen.queryByLabelText('Lọc theo đối tượng')).not.toBeInTheDocument();
  expect(currentSearch().has('gender')).toBe(false);

  const max = screen.getByLabelText('Giá đến (VNĐ)');
  await user.selectOptions(screen.getByLabelText('Thương hiệu'), 'Studio');
  await user.type(screen.getByLabelText('Giá từ (VNĐ)'), '200000');
  await user.type(max, '100000');
  await user.click(screen.getByRole('button', { name: 'Áp dụng bộ lọc' }));
  expect(screen.getByRole('alert')).toHaveTextContent('Giá cao nhất');
  expect(currentSearch().has('brand')).toBe(false);

  await user.clear(max);
  await user.type(max, '450000');
  await user.click(screen.getByRole('button', { name: 'Áp dụng bộ lọc' }));
  expect(Object.fromEntries(currentSearch())).toEqual({
    q: 'linen',
    categoryId: '2',
    brand: 'Studio',
    minPrice: '200000',
    maxPrice: '450000',
  });

  await user.click(screen.getByRole('button', { name: 'Bỏ lọc giá và thương hiệu' }));
  expect(Object.fromEntries(currentSearch())).toEqual({ q: 'linen', categoryId: '2' });
  await user.click(screen.getByRole('button', { name: 'Xóa từ khóa' }));
  expect(Object.fromEntries(currentSearch())).toEqual({ categoryId: '2' });
});
