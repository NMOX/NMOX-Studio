const shop = await (await fetch('/api/shop')).json();

function make(tag, text) {
  const made = document.createElement(tag);
  made.textContent = text;
  return made;
}

document.getElementById('products').append(...shop.products.map((product) => {
  const card = document.createElement('article');
  const picture = document.createElement('div');
  picture.style.background = product.colour;
  card.append(picture, make('h2', product.name), make('p', product.price));
  return card;
}));

document.getElementById('cart').append(...shop.cart.map((line) => {
  const row = document.createElement('tr');
  row.append(make('td', line.name), make('td', `× ${line.quantity}`), make('td', line.total));
  return row;
}));

document.getElementById('total').textContent = shop.total;
