import { useEffect, useRef, useState, type FormEvent } from "react";
import { Link, useSearchParams } from "react-router-dom";
import { useMutation } from "@tanstack/react-query";
import { useAiStatus, useProfile } from "../hooks/useShop";
import { useProducts } from "../hooks/useCatalog";
import { useSizeCharts } from "../hooks/useStore";
import { createChat } from "../api/ai";
import type { ChatRequest, ChatResponse, ChatTurn } from "../types/domain";
import { OrderItemSummary } from "../components/orders/OrderItemSummary";
import { ProductCard } from "../components/catalog/ProductCard";
import {
  SizeChartTable,
  measurementLabels,
} from "../components/catalog/SizeChartTable";
import { ErrorMessage } from "../components/ui/Feedback";
import { Button } from "../components/ui/Button";
import { Badge } from "../components/ui/Badge";
import { form, str, numberOrNull } from "../lib/format";
export function AdvisorPage() {
  const [params, setParams] = useSearchParams();
  const [session, setSession] = useState(0);
  return (
    <AdvisorConversation
      key={session}
      params={params}
      onEnd={() => {
        setParams({}, { replace: true });
        setSession((value) => value + 1);
      }}
    />
  );
}

function AdvisorConversation({ params, onEnd }: { params: URLSearchParams; onEnd: () => void }) {
  const status = useAiStatus();
  const profile = useProfile();
  const charts = useSizeCharts();
  const products = useProducts({ page: 0, size: 100 });
  const [message, setMessage] = useState(
    params.has("sizeChartCode") ? "Tư vấn size theo số đo của tôi." : "",
  );
  const [productId, setProductId] = useState(params.get("productId") || "");
  const [chartCode, setChartCode] = useState(params.get("sizeChartCode") || "");
  const [progress, setProgress] = useState("");
  const [orderLookup, setOrderLookup] = useState(false);
  const [detailsOpen, setDetailsOpen] = useState(params.has("sizeChartCode"));
  const [history, setHistory] = useState<
    { question: string; reply: ChatResponse }[]
  >([]);
  const activeRequest = useRef<AbortController | null>(null);
  const composer = useRef<HTMLTextAreaElement>(null);
  const transcript = useRef<HTMLDivElement>(null);
  useEffect(() => () => activeRequest.current?.abort(), []);
  const selectedProduct = products.data?.content.find(
    (p) => p.productId === Number(productId),
  );
  const selectedChartCode = productId
    ? selectedProduct?.sizeChartCode || ""
    : chartCode;
  const selectedChart = charts.data?.find((c) => c.code === selectedChartCode);
  const chat = useMutation({
    onSuccess: (reply, { request }) => {
      setHistory((previous) => [
        ...previous,
        { question: request.message, reply },
      ]);
      if (request.orderId === null) {
        setMessage("");
        setDetailsOpen(false);
      }
    },
    mutationFn: ({ request, controller }: { request: ChatRequest; controller: AbortController }) =>
      createChat(request, setProgress, controller.signal),
    onSettled: () => { activeRequest.current = null; },
  });

  useEffect(() => {
    const region = transcript.current;
    if (region) region.scrollTop = region.scrollHeight;
    if (!chat.isPending && history.length > 0 && !orderLookup)
      composer.current?.focus({ preventScroll: true });
  }, [chat.isPending, history.length, orderLookup]);

  function send(request: ChatRequest) {
    if (activeRequest.current) return;
    const controller = new AbortController();
    activeRequest.current = controller;
    setProgress("Đang xử lý yêu cầu…");
    chat.mutate({ request, controller });
  }

  function recentContext(): ChatTurn[] {
    const turns = history.slice(-6);
    const lastOrder = turns.map(({ reply }) => reply.mode).lastIndexOf("Tra cứu đơn hàng");
    return turns.slice(lastOrder + 1).flatMap<ChatTurn>(({ question, reply }) => {
      if (reply.mode === "Chính sách cửa hàng") return [];
      if (reply.mode === "Bảng size cửa hàng" || reply.mode === "Tư vấn size")
        return [{ question, answer: null }];
      return [{ question, answer: reply.answer.slice(0, 2000) }];
    });
  }

  function submitAdvice(event: FormEvent<HTMLFormElement>) {
    const fields = form(event);
    const text = str(fields, "message").trim();
    if (!text) return;
    const context = recentContext();
    send({
      message: text,
      ...(context.length ? { history: context } : {}),
      orderId: null,
      heightCm: detailsOpen ? numberOrNull(fields, "heightCm") : null,
      weightKg: detailsOpen ? numberOrNull(fields, "weightKg") : null,
      productId: productId ? Number(productId) : null,
      sizeChartCode: detailsOpen ? selectedChartCode || null : null,
      bustCm: detailsOpen ? numberOrNull(fields, "bustCm") : null,
      waistCm: detailsOpen ? numberOrNull(fields, "waistCm") : null,
      hipCm: detailsOpen ? numberOrNull(fields, "hipCm") : null,
      shoulderCm: detailsOpen ? numberOrNull(fields, "shoulderCm") : null,
      bodyShape: str(fields, "bodyShape") || null,
      allowExternalAi: fields.get("allowExternalAi") === "on",
    });
  }

  function lookupOrder(event: FormEvent<HTMLFormElement>) {
    const orderId = numberOrNull(form(event), "orderId");
    if (orderId === null) return;
    send({
      message: `Đơn hàng #${orderId}`,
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
      <div className="advisor-intro">
        <div className="advisor-seal">✧</div>
        <div className="eyebrow">TRỢ LÝ PHONG CÁCH CỦA BẠN</div>
        <h1>
          Thêm chút gợi ý.
          <br />
          <em>Đậm chất riêng bạn.</em>
        </h1>
        <p>Hỏi về phối đồ, chọn size, chính sách hoặc đơn hàng của bạn.</p>
        <Badge>
          {status.data?.configured
            ? "Trợ lý tư vấn sẵn sàng"
            : "Tư vấn số đo và hỗ trợ cửa hàng sẵn sàng"}
        </Badge>
        <p className="subtle">
          Nhập chiều cao và cân nặng để ước lượng size. Bạn có thể bổ sung số đo
          chi tiết để đối chiếu với bảng của sản phẩm.
        </p>
        <p>
          <Link className="text-button" to="/size-guide">
            Xem bảng size
          </Link>
          {" · "}
          <Link className="text-button" to="/policies">
            Chính sách và liên hệ
          </Link>
        </p>
        <ErrorMessage error={status.error} />
      </div>
      <div className="advisor-workspace">
        <div className="panel advisor-conversation">
          <header className="advisor-conversation-header">
            <h2>Trợ lý FORME</h2>
            {(history.length > 0 || chat.isPending) && (
              <button type="button" className="text-button" onClick={onEnd}>
                Kết thúc cuộc trò chuyện
              </button>
            )}
          </header>
          <div className="advisor-transcript" ref={transcript} role="log" aria-label="Nội dung cuộc trò chuyện">
            {history.map(({ question, reply }, index) => (
              <article className="advisor-turn" key={index}>
                {reply.mode !== "Tra cứu đơn hàng" && (
                  <p className="advisor-user-message">{question}</p>
                )}
                <div className="advisor-response">
                  <p className="advisor-answer">{reply.answer}</p>
                  {reply.orderLookup && reply.orderLookup.items.length > 0 && (
                    <>
                      <h3 className="advisor-order-items-title">Sản phẩm đã mua</h3>
                      <ul className="advisor-order-items">
                        {reply.orderLookup.items.map((item) => (
                          <li key={item.orderItemId}>
                            <OrderItemSummary item={item} />
                          </li>
                        ))}
                      </ul>
                    </>
                  )}
                  {reply.mode === "Tra cứu đơn hàng" && (
                    <Link
                      className="text-button"
                      to={reply.orderLookup ? `/orders/${reply.orderLookup.orderId}` : "/orders"}
                    >
                      {reply.orderLookup ? "Xem chi tiết đơn hàng" : "Xem đơn hàng của tôi"}
                    </Link>
                  )}
                  {reply.suggestedSize && !reply.sizeAdvice && (
                    <p>
                      Kích cỡ tham khảo: <strong>{reply.suggestedSize}</strong>.
                    </p>
                  )}
                  <div className="product-grid">
                    {reply.products.map((p) => (
                      <ProductCard key={p.productId} product={p} />
                    ))}
                  </div>
                </div>
              </article>
            ))}
            {chat.isPending && chat.variables?.request.orderId === null && (
              <p className="advisor-user-message">{chat.variables.request.message}</p>
            )}
            {chat.isPending && <p role="status">{progress}</p>}
          </div>
          {orderLookup && (
            <form onSubmit={lookupOrder} aria-labelledby="advisor-order-title">
              <h2 id="advisor-order-title">Tra cứu đơn hàng</h2>
              <label>
                Mã đơn hàng
                <input
                  name="orderId"
                  type="number"
                  min={1}
                  max={Number.MAX_SAFE_INTEGER}
                  step={1}
                  required
                  autoFocus
                  placeholder="Ví dụ: 123"
                />
              </label>
              <p className="subtle">
                Bạn có thể tìm mã đơn trong <Link to="/orders">lịch sử đơn hàng</Link>.
              </p>
              <div className="advisor-order-actions">
                <Button disabled={chat.isPending}>
                  {chat.isPending ? "Đang tra cứu…" : "Tra cứu"}
                </Button>
                <button
                  type="button"
                  className="text-button"
                  disabled={chat.isPending}
                  onClick={() => changeMode(false)}
                >
                  Quay lại tư vấn
                </button>
              </div>
            </form>
          )}
          <form hidden={orderLookup} onSubmit={submitAdvice}>
            <label>
              Bạn cần tư vấn điều gì?
              <textarea
                name="message"
                ref={composer}
                disabled={chat.isPending}
                rows={2}
                onKeyDown={(event) => {
                  if (event.key === "Enter" && !event.shiftKey && !event.nativeEvent.isComposing) {
                    event.preventDefault();
                    event.currentTarget.form?.requestSubmit();
                  }
                }}
                value={message}
                onChange={(e) => setMessage(e.target.value)}
                required
                maxLength={2000}
                placeholder={history.length
                  ? "Nhập câu hỏi tiếp theo…"
                  : "Ví dụ: Tôi cần trang phục đi làm dưới 500 nghìn"}
              />
            </label>
            {history.length === 0 && (
              <div className="advisor-quick-questions">
                {[
                  "Tư vấn size theo chiều cao và cân nặng.",
                  "Tôi nên mặc gì khi dự tiệc cưới ngoài trời?",
                  "Chính sách đổi trả như thế nào?",
                  "Phí vận chuyển và thời gian giao hàng?",
                ].map((q) => (
                  <button
                    type="button"
                    className="text-button"
                    key={q}
                    onClick={() => {
                      setMessage(q);
                      setDetailsOpen(q.startsWith("Tư vấn size"));
                    }}
                  >
                    {q}
                  </button>
                ))}
              </div>
            )}
            <details className="advisor-options" open={detailsOpen || undefined}>
              <summary>Tùy chọn tư vấn</summary>
              <label>
                Sản phẩm cần tư vấn (không bắt buộc)
                <select
                  name="productId"
                  value={productId}
                  onChange={(e) => setProductId(e.target.value)}
                >
                  <option value="">Chưa chọn sản phẩm</option>
                  {products.data?.content.map((p) => (
                    <option key={p.productId} value={p.productId}>
                      {p.productName}
                    </option>
                  ))}
                </select>
              </label>
              <details
                className="advisor-extra-fields"
                open={detailsOpen}
                onToggle={(event) => setDetailsOpen(event.currentTarget.open)}
              >
                <summary>Nhập chiều cao, cân nặng và số đo</summary>
                <label>
                  Bảng size
                  <select
                    value={selectedChartCode}
                    disabled={!!productId}
                    onChange={(e) => setChartCode(e.target.value)}
                  >
                    <option value="">Chọn bảng size phù hợp</option>
                    {charts.data?.map((c) => (
                      <option value={c.code} key={c.code}>
                        {c.name}
                      </option>
                    ))}
                  </select>
                </label>
                {productId && !selectedChartCode && (
                  <p className="subtle">
                    Sản phẩm này chưa có bảng size riêng. Vui lòng liên hệ cửa hàng
                    để được tư vấn.
                  </p>
                )}
                <ErrorMessage error={charts.error || products.error} />
                {selectedChart && (
                  <details>
                    <summary>Xem thông số bảng {selectedChart.name}</summary>
                    <SizeChartTable chart={selectedChart} />
                  </details>
                )}
                <div className="form-grid">
                  {(["bustCm", "waistCm", "hipCm", "shoulderCm"] as const).map(
                    (key) => (
                      <label key={key}>
                        {measurementLabels[key]} (cm)
                        <input
                          name={key}
                          type="number"
                          min={key === "shoulderCm" ? 20 : 30}
                          max={
                            key === "shoulderCm" ? 80 : key === "hipCm" ? 220 : 200
                          }
                          step="0.1"
                          placeholder={
                            selectedChart?.measurements.includes(key)
                              ? "Cần cho bảng đã chọn"
                              : "Không bắt buộc"
                          }
                        />
                      </label>
                    ),
                  )}
                  <label>
                    Chiều cao (cm)
                    <input
                      key={"h" + profile.data?.heightCm}
                      name="heightCm"
                      type="number"
                      min={50}
                      max={250}
                      step="0.1"
                      defaultValue={profile.data?.heightCm ?? ""}
                    />
                  </label>
                  <label>
                    Cân nặng (kg)
                    <input
                      key={"w" + profile.data?.weightKg}
                      name="weightKg"
                      type="number"
                      min={20}
                      max={350}
                      step="0.1"
                      defaultValue={profile.data?.weightKg ?? ""}
                    />
                  </label>
                  <label>
                    Dáng người (tham khảo)
                    <select name="bodyShape">
                      <option value="">Không cung cấp</option>
                      <option>Đồng hồ cát</option>
                      <option>Quả lê</option>
                      <option>Quả táo</option>
                      <option>Chữ nhật</option>
                    </select>
                  </label>
                </div>
              </details>
              <label className="checkbox">
                <input type="checkbox" name="allowExternalAi" /> Cho phép dùng
                Gemini để tư vấn thời trang với các lượt hỏi đáp gần đây.
              </label>
              <p className="subtle">
                Các ô số đo được xử lý tại cửa hàng. Chính
                sách và bảng size dùng được mà không cần bật Gemini.
              </p>
            </details>
            <div className="advisor-composer-actions">
              <button
                type="button"
                className="text-button"
                disabled={chat.isPending}
                onClick={() => changeMode(true)}
              >
                Tra cứu đơn hàng
              </button>
              <Button disabled={chat.isPending}>
                {chat.isPending ? "Đang xử lý…" : "Gửi câu hỏi ↗"}
              </Button>
            </div>
          </form>
          <ErrorMessage error={chat.error} />
        </div>
      </div>
    </section>
  );
}
