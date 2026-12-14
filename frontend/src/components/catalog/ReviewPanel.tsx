import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { createReview } from '../../api/catalog';
import { catalogKeys, useReviewEligibility } from '../../hooks/useCatalog';
import { form, str } from '../../lib/format';
import { useUIStore } from '../../stores/uiStore';
import { Button } from '../ui/Button';
import { ErrorMessage, Loading } from '../ui/Feedback';

export function ReviewPanel({ productId }: { productId: number }) {
  const eligibility = useReviewEligibility(productId);
  if (eligibility.isPending)
    return (
      <div className="panel">
        <Loading />
      </div>
    );
  if (eligibility.isError)
    return (
      <div className="panel">
        <ErrorMessage error={eligibility.error} />
        <button className="text-button" onClick={() => eligibility.refetch()}>
          Kiểm tra lại quyền đánh giá
        </button>
      </div>
    );
  if (eligibility.data?.canReview) return <ReviewForm key={productId} productId={productId} />;
  return (
    <div className="panel">
      <h3>Đánh giá sản phẩm</h3>
      <p className="subtle">
        {eligibility.data?.alreadyReviewed
          ? 'Bạn đã đánh giá sản phẩm này. Cảm ơn bạn đã chia sẻ trải nghiệm.'
          : 'Bạn chỉ có thể đánh giá sản phẩm đã mua sau khi đơn hàng được giao thành công.'}
      </p>
      {!eligibility.data?.alreadyReviewed && (
        <Link className="text-button" to="/orders">
          Theo dõi đơn hàng →
        </Link>
      )}
    </div>
  );
}

function ReviewForm({ productId }: { productId: number }) {
  const [image, setImage] = useState<File>();
  const [preview, setPreview] = useState('');
  const [imageError, setImageError] = useState('');
  const [submitted, setSubmitted] = useState(false);
  const qc = useQueryClient();
  const notify = useUIStore((s) => s.notify);
  useEffect(() => {
    if (!image) {
      setPreview('');
      return;
    }
    const url = URL.createObjectURL(image);
    setPreview(url);
    return () => URL.revokeObjectURL(url);
  }, [image]);
  const submit = useMutation({
    mutationFn: (fields: FormData) =>
      createReview(productId, {
        rating: Number(fields.get('rating')),
        comment: str(fields, 'comment'),
        image,
      }),
    onSuccess: () => {
      setSubmitted(true);
      qc.setQueryData(catalogKeys.reviewEligibility(productId), {
        canReview: false,
        deliveredPurchase: true,
        alreadyReviewed: true,
      });
      void qc.invalidateQueries({ queryKey: catalogKeys.reviews(productId) });
      notify('Cảm ơn bạn đã chia sẻ đánh giá.');
    },
  });
  if (submitted)
    return (
      <p className="panel" role="status">
        Đã gửi đánh giá. Cảm ơn bạn!
      </p>
    );
  return (
    <form className="panel customer-review-form" onSubmit={(e) => submit.mutate(form(e))}>
      <h3>Viết đánh giá</h3>
      <label>
        Điểm đánh giá
        <select name="rating" defaultValue="5">
          {[5, 4, 3, 2, 1].map((n) => (
            <option key={n} value={n}>
              {n} sao
            </option>
          ))}
        </select>
      </label>
      <label>
        Nội dung đánh giá
        <textarea name="comment" required maxLength={5000} />
      </label>
      <fieldset className="review-photo">
        <legend>
          Ảnh đánh giá <span>(không bắt buộc)</span>
        </legend>
        <label className="button outline review-file-button">
          {image ? 'Đổi ảnh từ máy' : 'Chọn ảnh từ máy'}
          <input
            type="file"
            accept="image/jpeg,image/png"
            aria-label="Chọn ảnh đánh giá"
            disabled={submit.isPending}
            onChange={(event) => {
              const selected = event.currentTarget.files?.[0];
              event.currentTarget.value = '';
              if (!selected) return;
              if (
                !['image/jpeg', 'image/png'].includes(selected.type) ||
                !selected.size ||
                selected.size > 5 * 1024 * 1024
              ) {
                setImageError('Vui lòng chọn ảnh JPG hoặc PNG hợp lệ, tối đa 5 MB.');
                return;
              }
              setImageError('');
              setImage(selected);
            }}
          />
        </label>
        <small>JPG hoặc PNG, tối đa 5 MB</small>
        {imageError && (
          <p role="alert">
            {imageError}{' '}
            <button type="button" className="text-button" onClick={() => setImageError('')}>
              Bỏ qua
            </button>
          </p>
        )}
        {image && preview && (
          <div className="review-preview">
            <img src={preview} alt="Xem trước ảnh đánh giá" />
            <button
              type="button"
              disabled={submit.isPending}
              className="text-button"
              onClick={() => {
                setImage(undefined);
                setImageError('');
              }}
            >
              Xóa ảnh
            </button>
          </div>
        )}
      </fieldset>
      <ErrorMessage error={submit.error} />
      <Button disabled={submit.isPending || !!imageError}>
        {submit.isPending ? 'Đang gửi…' : 'Gửi đánh giá'}
      </Button>
    </form>
  );
}
