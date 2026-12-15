import type { ReactNode } from 'react';
import { cn } from '../../lib/cn';

export function AuthFormLayout({
  children,
  signup,
}: {
  children: ReactNode;
  signup?: boolean;
}) {
  return (
    <div className={cn('auth-layout', signup && 'auth-layout--signup')}>
      <div className="auth-art">
        <img src="/assets/photos/product-1.jpg" alt="Tủ đồ tinh tế cho mỗi ngày" />
      </div>
      {children}
    </div>
  );
}
