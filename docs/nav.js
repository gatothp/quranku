(function () {
  'use strict';

  var NAV_H = 56;

  /* ── CSS ──────────────────────────────────────────────────────── */
  var CSS = '\
.site-nav {\
  position: fixed; top: 0; left: 0; right: 0;\
  z-index: 9000;\
  height: ' + NAV_H + 'px;\
  background: #1a7a4a;\
  box-shadow: 0 2px 10px rgba(0,0,0,.28);\
  font-family: Arial, sans-serif;\
}\
.site-nav__inner {\
  max-width: 1000px; height: 100%; margin: 0 auto;\
  display: flex; align-items: center; padding: 0 16px;\
  position: relative;\
}\
.site-nav__brand {\
  color: #fff; text-decoration: none;\
  font-size: 1.05rem; font-weight: 700;\
  display: flex; align-items: center; gap: 8px;\
  flex-shrink: 0; letter-spacing: .01em;\
}\
.site-nav__brand:hover { opacity: .9; }\
.site-nav__sep {\
  width: 1px; height: 20px;\
  background: rgba(255,255,255,.22);\
  margin: 0 14px; flex-shrink: 0;\
}\
.site-nav__links {\
  display: flex; gap: 2px; margin-left: auto;\
}\
.site-nav__link {\
  color: rgba(255,255,255,.75); text-decoration: none;\
  font-size: .875rem; padding: 7px 13px;\
  border-radius: 8px;\
  display: flex; align-items: center; gap: 6px;\
  transition: color .15s, background .15s;\
  white-space: nowrap;\
}\
.site-nav__link:hover {\
  color: #fff; background: rgba(255,255,255,.13);\
}\
.site-nav__link.active {\
  color: #1a7a4a; background: #fff; font-weight: 600;\
}\
.site-nav__link.active:hover { background: #f0f0f0; }\
.site-nav__toggle {\
  display: none; background: none; border: none;\
  cursor: pointer; padding: 9px;\
  margin-left: auto; border-radius: 8px;\
  transition: background .15s;\
  align-items: center; justify-content: center;\
}\
.site-nav__toggle:hover { background: rgba(255,255,255,.15); }\
.site-nav__hamburger {\
  display: block; width: 20px; height: 2px;\
  background: #fff; border-radius: 2px;\
  position: relative;\
  transition: background .2s;\
}\
.site-nav__hamburger::before,\
.site-nav__hamburger::after {\
  content: ""; position: absolute; left: 0;\
  width: 20px; height: 2px; background: #fff; border-radius: 2px;\
  transition: transform .25s cubic-bezier(.4,0,.2,1), top .25s cubic-bezier(.4,0,.2,1);\
}\
.site-nav__hamburger::before { top: -6px; }\
.site-nav__hamburger::after  { top: 6px; }\
.site-nav__toggle[aria-expanded="true"] .site-nav__hamburger { background: transparent; }\
.site-nav__toggle[aria-expanded="true"] .site-nav__hamburger::before { top: 0; transform: rotate(45deg); }\
.site-nav__toggle[aria-expanded="true"] .site-nav__hamburger::after  { top: 0; transform: rotate(-45deg); }\
@media (max-width: 600px) {\
  .site-nav__sep { display: none; }\
  .site-nav__toggle { display: flex; }\
  .site-nav__links {\
    display: none; position: absolute;\
    top: ' + NAV_H + 'px; left: 0; right: 0;\
    background: #145f38; flex-direction: column;\
    padding: 8px; gap: 2px;\
    box-shadow: 0 8px 24px rgba(0,0,0,.28);\
    margin-left: 0;\
  }\
  .site-nav__links.open {\
    display: flex;\
    animation: siteNavIn .2s ease both;\
  }\
  @keyframes siteNavIn {\
    from { opacity: 0; transform: translateY(-6px); }\
    to   { opacity: 1; transform: translateY(0); }\
  }\
  .site-nav__link { padding: 12px 16px; font-size: .95rem; border-radius: 8px; }\
  .site-nav__link.active { color: #fff; background: rgba(255,255,255,.18); }\
}';

  /* ── Inject styles ────────────────────────────────────────────── */
  var styleEl = document.createElement('style');
  styleEl.textContent = CSS;
  document.head.appendChild(styleEl);

  /* ── Active page detection ────────────────────────────────────── */
  var fname = (location.pathname.split('/').pop() || 'index.html').toLowerCase();

  var pages = [
    { href: 'index.html',   icon: '🏠', label: 'Beranda',   match: ['index.html', '', '/'] },
    { href: 'imanual.html', icon: '📖', label: 'Panduan',   match: ['imanual.html'] },
    { href: 'privacy.html', icon: '🔒', label: 'Privasi',   match: ['privacy.html'] },
    { href: 'terms.html',   icon: '📋', label: 'Ketentuan', match: ['terms.html'] }
  ];

  var linksHtml = pages.map(function (p) {
    var active = p.match.indexOf(fname) !== -1 ? ' active' : '';
    return '<a href="' + p.href + '" class="site-nav__link' + active + '" role="menuitem">'
         + '<span aria-hidden="true">' + p.icon + '</span>' + p.label + '</a>';
  }).join('');

  /* ── Build nav element ────────────────────────────────────────── */
  var nav = document.createElement('nav');
  nav.className = 'site-nav';
  nav.setAttribute('aria-label', 'Navigasi utama');
  nav.innerHTML =
    '<div class="site-nav__inner">'
  + '<a href="index.html" class="site-nav__brand"><span aria-hidden="true">☪</span>Quranku</a>'
  + '<div class="site-nav__sep" aria-hidden="true"></div>'
  + '<div class="site-nav__links" id="siteNavLinks" role="menubar">' + linksHtml + '</div>'
  + '<button class="site-nav__toggle" id="siteNavToggle" aria-label="Buka menu" aria-expanded="false" aria-controls="siteNavLinks">'
  + '<span class="site-nav__hamburger" aria-hidden="true"></span>'
  + '</button>'
  + '</div>';

  /* Remove existing <header> so nav replaces it cleanly */
  var existingHeader = document.querySelector('header');
  if (existingHeader) existingHeader.remove();

  document.body.insertBefore(nav, document.body.firstChild);

  /* ── Adjust layout ────────────────────────────────────────────── */
  var viewer = document.getElementById('viewer'); /* imanual.html */
  if (viewer) {
    viewer.style.top = NAV_H + 'px';
  } else {
    /* Bump body padding so fixed nav doesn't overlap content */
    var current = parseInt(getComputedStyle(document.body).paddingTop, 10) || 0;
    if (current < NAV_H) {
      document.body.style.paddingTop = NAV_H + 'px';
    }
  }

  /* ── Toggle (mobile) ──────────────────────────────────────────── */
  var toggle = document.getElementById('siteNavToggle');
  var links  = document.getElementById('siteNavLinks');

  toggle.addEventListener('click', function (e) {
    e.stopPropagation();
    var open = links.classList.toggle('open');
    toggle.setAttribute('aria-expanded', String(open));
  });

  document.addEventListener('click', function (e) {
    if (!nav.contains(e.target) && links.classList.contains('open')) {
      links.classList.remove('open');
      toggle.setAttribute('aria-expanded', 'false');
    }
  });

  document.addEventListener('keydown', function (e) {
    if (e.key === 'Escape' && links.classList.contains('open')) {
      links.classList.remove('open');
      toggle.setAttribute('aria-expanded', 'false');
      toggle.focus();
    }
  });
})();
