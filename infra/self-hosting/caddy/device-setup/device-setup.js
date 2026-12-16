// Requirement 119: the QR code of this page's address, drawn as SVG by qrcode-generator (MIT, qrcode.js).
(function () {
  var target = document.getElementById('qr');
  if (!target || typeof qrcode !== 'function') {
    return;
  }
  var code = qrcode(0, 'M');
  code.addData(target.getAttribute('data-address'));
  code.make();
  var svg = new DOMParser().parseFromString(code.createSvgTag({ cellSize: 5, margin: 2, scalable: true }), 'image/svg+xml');
  target.appendChild(document.importNode(svg.documentElement, true));
})();
