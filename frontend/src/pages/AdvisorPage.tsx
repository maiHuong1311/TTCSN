import { useEffect, useRef, useState, type FormEvent } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { useMutation } from '@tanstack/react-query';
import { createChat } from '../api/ai';
import { AdvisorProductCard } from '../components/advisor/AdvisorProductCard';
import { OrderItemSummary } from '../components/orders/OrderItemSummary';
import { ErrorMessage } from '../components/ui/Feedback';
import { Button } from '../components/ui/Button';
import { Icon } from '../components/ui/Icon';
import { form, numberOrNull } from '../lib/format';
import type { ChatRequest, ChatResponse, ChatTurn } from '../types/domain';

type Turn = { question: string; reply: ChatResponse };

const conversationStarters = [
  'Gợi ý trang phục đi làm',
  'Tư vấn size cho tôi',
  'Chính sách đổi trả thế nào?',
];

export function AdvisorPage() {
  const [params, setParams] = useSearchParams();
  const [session, setSession] = useState(0);
  return (
    <AdvisorConversation
      key={`${session}:${params}`}
      params={params}
      onEnd={() => {
        setParams({}, { replace: true });
        setSession((value) => value + 1);
      }}
    />
  );
}

function AdvisorConversation({ params, onEnd }: { params: URLSearchParams; onEnd: () => void }) {
  const chart = params.get('sizeChartCode');
  const targetProduct = Number(params.get('productId'));
  const [message, setMessage] = useState(chart ? 'Tư vấn size theo số đo của tôi.' : '');
  const [progress, setProgress] = useState('');
  const [orderLookup, setOrderLookup] = useState(false);
  const [allowExternalAi, setAllowExternalAi] = useState(false);
  const [history, setHistory] = useState<Turn[]>([]);
  const activeRequest = useRef<AbortController | null>(null);
  const composer = useRef<HTMLTextAreaElement>(null);
  const transcript = useRef<HTMLDivElement>(null);
  const followTranscript = useRef(true);
  const latestContext = history[history.length - 1]?.reply.context;
  useEffect(() => () => activeRequest.current?.abort(), []);

  const chat = useMutation({
    mutationFn: ({ request, controller }: { request: ChatRequest; controller: AbortController }) =>
      createChat(request, setProgress, controller.signal),
    onSuccess: (reply, { request }) => {
      setHistory((turns) => [...turns, { question: request.message, reply }]);
      if (request.orderId === null) setMessage('');
    },
    onSettled: () => { activeRequest.current = null; },
  });

  useEffect(() => {
    const region = transcript.current;
    if (region && followTranscript.current) region.scrollTop = region.scrollHeight;
    if (!chat.isPending && history.length > 0 && !orderLookup) {
      composer.current?.focus({ preventScroll: true });
    }
  }, [chat.isPending, history.length, orderLookup, progress]);

  function send(request: ChatRequest) {
    if (activeRequest.current) return;
    const controller = new AbortController();
    activeRequest.current = controller;
    followTranscript.current = true;
    setProgress('Đang xử lý yêu cầu…');
    chat.mutate({ request, controller });
  }

  function stylingHistory(): ChatTurn[] {
    const turns: ChatTurn[] = [];
    for (const { question, reply } of history.slice(-6).reverse()) {
      if (latestContext) {
        if (!['OUTFIT', 'STYLING'].includes(latestContext.intent)
          || reply.context?.intent !== latestContext.intent) break;
      } else if (!['Gemini API', 'Gemini + RAG', 'Gợi ý local', 'Gợi ý theo dữ liệu cửa hàng'].includes(reply.mode)) {
        break;
      }
      turns.unshift({ question, answer: reply.answer.slice(0, 2000) });
    }
    return turns;
  }

  function sendAdvice(question: string, productId?: number) {
    const text = question.trim();
    if (!text) return;
    const context = stylingHistory();
    const fromSizeLink = history.length === 0 && !!chart;
    const linkedProduct = fromSizeLink && Number.isSafeInteger(targetProduct) && targetProduct > 0
      ? targetProduct
      : null;
    send({
      message: text,
      ...(latestContext ? { context: latestContext } : {}),
      ...(context.length ? { history: context } : {}),
      orderId: null,
      heightCm: null,
      weightKg: null,
      productId: productId ?? linkedProduct,
      sizeChartCode: fromSizeLink ? chart : null,
      allowExternalAi,
    });
  }

  function lookupOrder(event: FormEvent<HTMLFormElement>) {
    const orderId = numberOrNull(form(event), 'orderId');
    if (orderId === null) return;
    send({
      message: `Đơn hàng #${orderId}`,
      ...(latestContext ? { context: latestContext } : {}),
      orderId,
      heightCm: null,
      weightKg: null,
      allowExternalAi: false,
    });
  }

  function changeMode(lookup: boolean) {
    chat.reset();
    setOrderLookup(lookup);
  }

  return (
    <section className="section advisor-page">
      <div className="advisor-conversation">
        <header className="advisor-conversation-header">
          <div className="advisor-heading">
            <span className="advisor-avatar"><Icon name="spark" size={23} /></span>
            <div>
              <h1>Trợ lý FORME</h1>
              <p>Phối đồ, chọn size và hỗ trợ mua sắm</p>
            </div>
          </div>
          {(history.length > 0 || chat.isPending) && (
            <button type="button" className="advisor-end" onClick={onEnd}>
              <Icon name="close" size={16} />
              Kết thúc cuộc trò chuyện
            </button>
          )}
        </header>

        <div
          ref={transcript}
          className="advisor-transcript"
          role="log"
          aria-label="Nội dung cuộc trò chuyện"
          tabIndex={0}
          onScroll={(event) => {
            const region = event.currentTarget;
            followTranscript.current = region.scrollHeight - region.scrollTop - region.clientHeight < 80;
          }}
        >
          {!history.length && !chat.isPending && (
            <div className="advisor-welcome">
              <p className="advisor-answer">Xin chào! Bạn muốn FORME giúp gì hôm nay?</p>
              <div className="advisor-quick-questions">
                {conversationStarters.map((question) => (
                  <button
                    type="button"
                    key={question}
                    disabled={orderLookup}
                    onClick={() => sendAdvice(question)}
                  >
                    {question}
                  </button>
                ))}
              </div>
            </div>
          )}
          {history.map(({ question, reply }, index) => (
            <article className="advisor-turn" key={index}>
              {reply.mode !== 'Tra cứu đơn hàng' && (
                <p className="advisor-user-message"><span className="visually-hidden">Bạn: </span>{question}</p>
              )}
              <div className="advisor-response">
                <p className="advisor-answer"><span className="visually-hidden">FORME: </span>{reply.answer}</p>
                {reply.orderLookup && reply.orderLookup.items.length > 0 && (
                  <>
                    <h2 className="advisor-order-items-title">Sản phẩm đã mua</h2>
                    <ul className="advisor-order-items">
                      {reply.orderLookup.items.map((item) => (
                        <li key={item.orderItemId}><OrderItemSummary item={item} /></li>
                      ))}
                    </ul>
                  </>
                )}
                {reply.mode === 'Tra cứu đơn hàng' && (
                  <Link className="text-button" to={reply.orderLookup ? `/orders/${reply.orderLookup.orderId}` : '/orders'}>
                    {reply.orderLookup ? 'Xem chi tiết đơn hàng' : 'Xem đơn hàng của tôi'}
                  </Link>
                )}
                {reply.products.length > 0 && (
                  <ul className="advisor-products">
                    {reply.products.map((product) => {
                      const choosing = !chat.isPending && !orderLookup
                        && ((latestContext?.stage === 'CONFIRM_PRODUCT' && index === history.length - 1
                          && latestContext.choiceProductIds.includes(product.productId))
                          || (latestContext?.stage === 'SELECT_PRODUCT' && reply.context?.intent !== 'SIZE'
                            && latestContext.suggestedProductIds.includes(product.productId)));
                      return <AdvisorProductCard
                        key={product.productId}
                        product={product}
                        onChoose={choosing ? () => sendAdvice(product.productName, product.productId) : undefined}
                      />;
                    })}
                  </ul>
                )}
              </div>
            </article>
          ))}
          {chat.isPending && chat.variables?.request.orderId === null && (
            <p className="advisor-user-message">{chat.variables.request.message}</p>
          )}
          {chat.isPending && (
            <p className="advisor-progress" role="status"><span aria-hidden="true" />{progress}</p>
          )}
        </div>

        <div className="advisor-input-area">
          {orderLookup ? (
            <form className="advisor-order-form" onSubmit={lookupOrder} aria-label="Tra cứu đơn hàng">
              <label>
                Mã đơn hàng
                <input name="orderId" type="number" min={1} max={Number.MAX_SAFE_INTEGER}
                  step={1} required autoFocus placeholder="Ví dụ: 123" />
              </label>
              <div className="advisor-composer-actions">
                <button type="button" className="text-button" disabled={chat.isPending}
                  onClick={() => changeMode(false)}>Quay lại tư vấn</button>
                <Button disabled={chat.isPending}>{chat.isPending ? 'Đang tra cứu…' : 'Tra cứu'}</Button>
              </div>
            </form>
          ) : (
            <form onSubmit={(event) => { event.preventDefault(); sendAdvice(message); }}>
              <div className="advisor-composer">
                <label htmlFor="advisor-message" className="visually-hidden">Bạn cần tư vấn điều gì?</label>
                <textarea
                  id="advisor-message"
                  name="message"
                  ref={composer}
                  readOnly={chat.isPending}
                  rows={2}
                  value={message}
                  onChange={(event) => setMessage(event.target.value)}
                  onKeyDown={(event) => {
                    if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
                      event.preventDefault();
                      event.currentTarget.form?.requestSubmit();
                    }
                  }}
                  required
                  maxLength={2000}
                  placeholder="Nhập tin nhắn cho FORME…"
                />
                <Button disabled={chat.isPending || !message.trim()} aria-label="Gửi câu hỏi">
                  Gửi <Icon name="arrow" size={17} />
                </Button>
              </div>
              <div className="advisor-composer-actions">
                <button type="button" className="text-button advisor-order-link" disabled={chat.isPending}
                  onClick={() => changeMode(true)}><Icon name="truck" size={17} /> Tra cứu đơn hàng</button>
                <label className="advisor-consent">
                  <input type="checkbox" checked={allowExternalAi} disabled={chat.isPending}
                    onChange={(event) => setAllowExternalAi(event.target.checked)} />
                  Cho phép Gemini hỗ trợ gợi ý phối đồ
                </label>
              </div>
            </form>
          )}
          <ErrorMessage error={chat.error} />
        </div>
      </div>
      <nav className="advisor-resources" aria-label="Hỗ trợ mua sắm">
        <Link to="/size-guide">Bảng size</Link>
        <Link to="/policies">Chính sách và liên hệ</Link>
      </nav>
    </section>
  );
}
