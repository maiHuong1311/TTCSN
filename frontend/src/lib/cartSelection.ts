import type { CartItem } from '../types/domain';

export function canCheckoutItem(item: CartItem) {
  return item.quantity <= item.stockQuantity;
}

export function cartSelection(params: URLSearchParams): number[] | undefined {
  const raw = params.get('items');
  if (raw === null) return undefined;
  const parts = raw.split(',');
  const ids = parts.map(Number);
  if (parts.some((part, index) => !/^[1-9]\d*$/.test(part) || !Number.isSafeInteger(ids[index]))) {
    return [];
  }
  return new Set(ids).size === ids.length ? ids : [];
}

export function cartSelectionSearch(ids: number[]) {
  return '?' + new URLSearchParams({ items: ids.join(',') }).toString();
}
