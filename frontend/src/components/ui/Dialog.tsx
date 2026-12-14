import { useEffect, useId, useRef } from 'react';
import { Icon } from './Icon';
export function Dialog({
  title,
  className,
  onClose,
  children,
}: {
  title: string;
  className?: string;
  onClose: () => void;
  children: React.ReactNode;
}) {
  const titleId = useId();
  const ref = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    ref.current?.showModal();
  }, []);
  return (
    <dialog
      ref={ref}
      onCancel={onClose}
      aria-labelledby={titleId}
      className={className ? `dialog ${className}` : 'dialog'}
    >
      <div className="dialog-head">
        <h2 id={titleId}>{title}</h2>
        <button aria-label="Đóng hộp thoại" className="icon-button" onClick={onClose}>
          <Icon name="close" />
        </button>
      </div>
      {children}
    </dialog>
  );
}
