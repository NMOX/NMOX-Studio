import { readFile } from 'node:fs/promises';
import { createServer } from 'node:http';
import { inWords, lineTotal, total } from './src/cart.ts';
import { catalog, find } from './src/catalog.ts';

const PORT = Number(process.env.PORT ?? 4173);
const PAGES = { '/': ['index.html', 'text/html'], '/shop.css': ['shop.css', 'text/css'], '/shop.js': ['shop.js', 'text/javascript'] };
const CART = [{ id: 'mug', quantity: 10 }, { id: 'lantern', quantity: 1 }];

/** What the page shows: every sum is made by src/cart.ts, the code under test. */
function shop() {
  return {
    products: catalog.map((p) => ({ ...p, price: inWords(p.price) })),
    cart: CART.map((line) => ({ name: find(line.id).name, quantity: line.quantity, total: inWords(lineTotal(line)) })),
    total: inWords(total(CART)),
  };
}

createServer(async (request, response) => {
  const page = PAGES[request.url];
  if (page) {
    response.writeHead(200, { 'Content-Type': `${page[1]}; charset=utf-8` });
    response.end(await readFile(new URL(`public/${page[0]}`, import.meta.url)));
  } else if (request.url === '/api/shop') {
    response.writeHead(200, { 'Content-Type': 'application/json' });
    response.end(JSON.stringify(shop()));
  } else {
    response.writeHead(404).end();
  }
}).on('error', (why) => {
  console.error(why.code === 'EADDRINUSE'
    ? `Port ${PORT} is in use by another program (EADDRINUSE). Stop it, or set PORT to another number.`
    : why.message);
  process.exit(1);
}).listen(PORT, '127.0.0.1', () => console.log(`The shop is open: http://localhost:${PORT}/`));
