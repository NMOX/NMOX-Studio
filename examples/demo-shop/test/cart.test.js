import assert from 'node:assert/strict';
import { test } from 'node:test';
import { inWords, lineTotal, total } from '../src/cart.ts';

test('a line costs its price times its quantity', () => {
  assert.equal(lineTotal({ id: 'mug', quantity: 3 }), 2700);
});

// This one fails on purpose. The mistake is one character in src/cart.ts.
test('ten of one thing cost a tenth less', () => {
  assert.equal(lineTotal({ id: 'mug', quantity: 10 }), 8100);
});

test('a cart is the sum of its lines', () => {
  assert.equal(total([{ id: 'lantern', quantity: 1 }, { id: 'rope', quantity: 2 }]), 7900);
});

test('a price is read as money', () => {
  assert.equal(inWords(8100), '€81.00');
});

test('what the shop does not have is said', () => {
  assert.throws(() => lineTotal({ id: 'anchor', quantity: 1 }), /no anchor/);
});
