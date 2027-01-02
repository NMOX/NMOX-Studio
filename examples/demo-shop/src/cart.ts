import { find } from './catalog.ts';

export interface Line {
  id: string;
  quantity: number;
}

/** Ten or more of one thing cost a tenth less. */
const ENOUGH = 10;

export function lineTotal({ id, quantity }: Line): number {
  const full = find(id).price * quantity;
  return quantity > ENOUGH ? full * 0.9 : full;
}

export function total(lines: readonly Line[]): number {
  return lines.reduce((sum, line) => sum + lineTotal(line), 0);
}

export function inWords(cents: number): string {
  return new Intl.NumberFormat('en', { style: 'currency', currency: 'EUR' }).format(cents / 100);
}
