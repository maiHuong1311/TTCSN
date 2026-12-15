import { afterEach, expect, it, vi } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { AdvisorPage } from './AdvisorPage';
import { SizeGuidePage } from './SizeGuidePage';
import * as ai from '../api/ai';
import { colorProduct } from '../test/catalogFixture';
import type { ChatContext } from '../types/domain';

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
it('sends natural-language measurements and retains the size guide link', async () => {
  const chat = vi.spyOn(ai, 'createChat').mockResolvedValue({
    mode: 'Bảng size cửa hàng',
    answer: 'Gợi ý size M.',
    suggestedSize: 'M',
    sizeAdvice: { chartCode: 'SIZE_QUAN_NU', chartName: 'Quần nữ', size: 'M', explanation: 'Gợi ý size M.' },
    products: [],
  });
  mount(<AdvisorPage />, '/advisor?sizeChartCode=SIZE_QUAN_NU');
  const user = userEvent.setup();
  expect(screen.queryByText('Tùy chọn tư vấn')).not.toBeInTheDocument();
  const composer = screen.getByRole('textbox', { name: 'Bạn cần tư vấn điều gì?' });
  await user.clear(composer);
  await user.type(composer, 'Vòng eo 67 cm, vòng ba 92 cm.');
  await user.click(screen.getByRole('button', { name: 'Gửi câu hỏi' }));
  await waitFor(() =>
    expect(chat).toHaveBeenCalledWith(
      expect.objectContaining({
        message: 'Vòng eo 67 cm, vòng ba 92 cm.',
        sizeChartCode: 'SIZE_QUAN_NU',
        allowExternalAi: false,
      }),
      expect.any(Function),
      expect.any(AbortSignal),
    ),
  );
  expect(await screen.findByText(/Gợi ý size M\./)).toBeInTheDocument();
});

it('sends the previous size state and selected product ID when the shopper selects a match', async () => {
  const context: ChatContext = {
    intent: 'SIZE', stage: 'CONFIRM_PRODUCT', productId: null, sizeChartCode: null,
    measurements: { heightCm: 158, weightKg: 45, bustCm: null, waistCm: null, hipCm: null, shoulderCm: null },
    suggestedProductIds: [], choiceProductIds: [1],
  };
  const chat = vi.spyOn(ai, 'createChat')
    .mockResolvedValueOnce({ mode: 'Xác nhận sản phẩm', answer: 'Bạn chọn mẫu nhé.',
      products: [colorProduct], suggestedSize: null, context })
    .mockResolvedValueOnce({ mode: 'Bảng size cửa hàng', answer: 'Bạn gửi thêm vòng ngực nhé.',
      products: [colorProduct], suggestedSize: null });
  mount(<AdvisorPage />);
  const user = userEvent.setup();
  await user.type(screen.getByRole('textbox', { name: 'Bạn cần tư vấn điều gì?' }), 'Tư vấn size áo mẫu{Enter}');
  const choose = await screen.findByRole('button', { name: `Chọn ${colorProduct.productName}` });
  expect(screen.getByRole('img', { name: colorProduct.productName })).toHaveAttribute('src', '/assets/white.jpg');
  await user.click(choose);
  expect(await screen.findByText(/Bạn gửi thêm vòng ngực nhé/)).toBeInTheDocument();
  expect(chat.mock.calls[1][0]).toEqual(expect.objectContaining({ context, productId: 1 }));
});

it('shows the order and purchased product photo without repeating the question', async () => {
  const chat = vi.spyOn(ai, 'createChat').mockResolvedValue({
    mode: 'Tra cứu đơn hàng',
    answer: 'Đơn hàng #123\nTrạng thái: Đang giao hàng\nVị trí đơn hàng: Trạm phân loại nội thành Hà Nội',
    suggestedSize: null,
    products: [],
    orderLookup: {
      orderId: 123,
      items: [{
        orderItemId: 1,
        variantId: 2,
        productId: 3,
        productName: 'Áo sơ mi',
        color: 'Trắng',
        size: 'M',
        quantity: 2,
        unitPrice: 234500,
        imageUrl: '/assets/photos/product-3.jpg',
      }],
    },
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

  expect(await screen.findByText(/Vị trí đơn hàng: Trạm phân loại nội thành Hà Nội/)).toBeInTheDocument();
  expect(screen.queryByText('Bạn:')).not.toBeInTheDocument();
  expect(screen.getByText('Áo sơ mi')).toBeInTheDocument();
  expect(screen.getByRole('img', { name: 'Áo sơ mi — Trắng' })).toHaveAttribute(
    'src',
    '/assets/photos/product-3.jpg',
  );
  expect(chat).toHaveBeenCalledWith(
    {
      message: 'Đơn hàng #123',
      orderId: 123,
      heightCm: null,
      weightKg: null,
      allowExternalAi: false,
    },
    expect.any(Function),
    expect.any(AbortSignal),
  );
  expect(screen.getByRole('link', { name: 'Xem chi tiết đơn hàng' })).toHaveAttribute(
    'href',
    '/orders/123',
  );
  await user.click(screen.getByRole('button', { name: 'Quay lại tư vấn' }));
  expect(screen.getByRole('textbox', { name: 'Bạn cần tư vấn điều gì?' })).toBeVisible();
});
it('continues the conversation on Enter and clears it when the user ends it', async () => {
  const firstReply = 'Bạn có thể phối sơ mi và quần tây.';
  const chat = vi.spyOn(ai, 'createChat')
    .mockResolvedValueOnce({ mode: 'Gợi ý local', answer: firstReply, suggestedSize: null, products: [] })
    .mockResolvedValue({ mode: 'Gợi ý local', answer: 'Thử sơ mi màu be.', suggestedSize: null, products: [] });
  mount(<AdvisorPage />);
  const user = userEvent.setup();
  const composer = () => screen.getByRole('textbox', { name: 'Bạn cần tư vấn điều gì?' });

  await user.type(composer(), 'Tư vấn phối đồ đi làm{Enter}');
  await screen.findByText(firstReply);
  expect(composer()).toHaveFocus();
  await user.type(composer(), 'Vậy có màu be không?{Enter}');
  await screen.findByText('Thử sơ mi màu be.');
  expect(chat.mock.calls[1][0].history).toEqual([
    { question: 'Tư vấn phối đồ đi làm', answer: firstReply },
  ]);
  expect(screen.getByText(firstReply)).toBeInTheDocument();

  await user.click(screen.getByRole('button', { name: 'Kết thúc cuộc trò chuyện' }));
  expect(screen.queryByText(firstReply)).not.toBeInTheDocument();
  await user.type(composer(), 'Tư vấn đi tiệc{Enter}');
  await waitFor(() => expect(chat).toHaveBeenCalledTimes(3));
  expect(chat.mock.calls[2][0].history).toBeUndefined();
});
it('shows the supplied hip measurement column as Vòng ba in size tables', () => {
  mount(<SizeGuidePage />, '/size-guide');
  expect(
    screen.getByRole('columnheader', { name: 'Vòng ba (cm)' }),
  ).toBeInTheDocument();
  expect(screen.getByText('90–94')).toBeInTheDocument();
});
