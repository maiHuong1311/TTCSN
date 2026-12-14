import { afterEach, expect, it, vi } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { AdvisorPage } from './AdvisorPage';
import { SizeGuidePage } from './SizeGuidePage';
import * as ai from '../api/ai';

const charts = [
  {
    id: 2,
    code: 'SIZE_QUAN_NU',
    name: 'Quần nữ',
    appliesTo: 'Quần jean, quần tây',
    measurements: ['waistCm', 'hipCm'],
    rows: [
      {
        size: 'M',
        ranges: { waistCm: { min: 66, max: 70 }, hipCm: { min: 90, max: 94 } },
      },
    ],
  },
];
vi.mock('../hooks/useShop', () => ({
  useAiStatus: () => ({ data: { configured: false } }),
  useProfile: () => ({ data: { heightCm: null, weightKg: null } }),
}));
vi.mock('../hooks/useCatalog', () => ({
  useProducts: () => ({ data: { content: [] } }),
}));
vi.mock('../hooks/useStore', () => ({
  useSizeCharts: () => ({ data: charts }),
}));
function mount(element: React.ReactNode, path = '/advisor') {
  return render(
    <QueryClientProvider
      client={
        new QueryClient({ defaultOptions: { mutations: { retry: false } } })
      }
    >
      <MemoryRouter initialEntries={[path]}>{element}</MemoryRouter>
    </QueryClientProvider>,
  );
}
afterEach(() => vi.restoreAllMocks());
it('sends body measurements with the Vòng ba label and requires opt-in for Gemini', async () => {
  const chat = vi
    .spyOn(ai, 'createChat')
    .mockResolvedValue({
      mode: 'Bảng size cửa hàng',
      answer: 'Gợi ý size M.',
      suggestedSize: 'M',
      products: [],
    });
  mount(<AdvisorPage />, '/advisor?sizeChartCode=SIZE_QUAN_NU');
  const user = userEvent.setup();
  expect(screen.queryByLabelText('Vòng mông (cm)')).not.toBeInTheDocument();
  await user.type(screen.getByLabelText('Vòng eo (cm)'), '67');
  await user.type(screen.getByLabelText('Vòng ba (cm)'), '92');
  await user.click(screen.getByRole('button', { name: 'Gửi câu hỏi ↗' }));
  await waitFor(() =>
    expect(chat).toHaveBeenCalledWith(
      expect.objectContaining({
        waistCm: 67,
        hipCm: 92,
        sizeChartCode: 'SIZE_QUAN_NU',
        allowExternalAi: false,
      }),
      expect.any(Function),
    ),
  );
  expect(await screen.findByText('Gợi ý size M.')).toBeInTheDocument();
});
it('looks up the order using only its number and links to its details', async () => {
  const chat = vi.spyOn(ai, 'createChat').mockResolvedValue({
    mode: 'Tra cứu đơn hàng',
    answer: 'Trạng thái: Đang giao hàng',
    suggestedSize: null,
    products: [],
  });
  mount(<AdvisorPage />);
  const user = userEvent.setup();

  await user.click(screen.getByRole('button', { name: 'Tra cứu đơn hàng' }));
  expect(screen.queryByRole('textbox')).not.toBeInTheDocument();
  expect(screen.queryByRole('combobox')).not.toBeInTheDocument();
  expect(screen.queryByRole('checkbox')).not.toBeInTheDocument();
  expect(screen.getAllByRole('spinbutton')).toHaveLength(1);
  await user.type(screen.getByRole('spinbutton', { name: 'Mã đơn hàng' }), '123');
  await user.click(screen.getByRole('button', { name: 'Tra cứu' }));

  expect(await screen.findByText('Trạng thái: Đang giao hàng')).toBeInTheDocument();
  expect(chat).toHaveBeenCalledWith(
    {
      message: 'Đơn hàng #123',
      orderId: 123,
      heightCm: null,
      weightKg: null,
      allowExternalAi: false,
    },
    expect.any(Function),
  );
  expect(screen.getByRole('link', { name: 'Xem chi tiết đơn hàng' })).toHaveAttribute(
    'href',
    '/orders/123',
  );
  await user.click(screen.getByRole('button', { name: 'Quay lại tư vấn' }));
  expect(screen.getByRole('textbox', { name: 'Bạn cần tư vấn điều gì?' })).toBeVisible();
});
it('shows the supplied hip measurement column as Vòng ba in size tables', () => {
  mount(<SizeGuidePage />, '/size-guide');
  expect(
    screen.getByRole('columnheader', { name: 'Vòng ba (cm)' }),
  ).toBeInTheDocument();
  expect(screen.getByText('90–94')).toBeInTheDocument();
});
