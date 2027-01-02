export interface Product {
  id: string;
  name: string;
  /** In cents, so that no price is ever rounded. */
  price: number;
  colour: string;
}

export const catalog: readonly Product[] = [
  { id: 'lantern', name: 'Storm lantern', price: 4800, colour: '#d98e04' },
  { id: 'mug', name: 'Enamel mug', price: 900, colour: '#2f6f8f' },
  { id: 'rope', name: 'Hemp rope, 10 m', price: 1550, colour: '#8a6d3b' },
  { id: 'compass', name: 'Brass compass', price: 3200, colour: '#4f7f5b' },
];

export function find(id: string): Product {
  const product = catalog.find((p) => p.id === id);
  if (!product) {
    throw new Error(`There is no ${id} in the shop`);
  }
  return product;
}
