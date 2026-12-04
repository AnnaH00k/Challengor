// Cookie consent for Google Analytics, used by the website and the web app (/app/).
// Analytics only loads after "Accept". "Decline" loads nothing. The choice is kept in localStorage,
// and any link with data-consent-open (footer "Cookie settings") shows the banner again.
// When AdSense comes, Google's own consent message replaces this file.
(function () {
    var GA_ID = 'G-DZWMD4C8X2';
    var KEY = 'challengor-consent';
    var loaded = false;

    function stored() {
        try { return localStorage.getItem(KEY); } catch (e) { return null; }
    }

    function store(value) {
        try { localStorage.setItem(KEY, value); } catch (e) { /* private mode: ask again next visit */ }
    }

    function loadAnalytics() {
        if (loaded) return;
        loaded = true;
        window.dataLayer = window.dataLayer || [];
        window.gtag = function () { window.dataLayer.push(arguments); };
        gtag('consent', 'default', {
            ad_storage: 'denied', ad_user_data: 'denied', ad_personalization: 'denied',
            analytics_storage: 'granted'
        });
        gtag('js', new Date());
        gtag('config', GA_ID);
        var s = document.createElement('script');
        s.async = true;
        s.src = 'https://www.googletagmanager.com/gtag/js?id=' + GA_ID;
        document.head.appendChild(s);
    }

    // Removes the Analytics cookies after someone declines who had accepted before.
    function clearAnalyticsCookies() {
        var host = location.hostname;
        document.cookie.split(';').forEach(function (c) {
            var name = c.split('=')[0].trim();
            if (name.indexOf('_ga') !== 0) return;
            ['', host, '.' + host].forEach(function (domain) {
                document.cookie = name + '=; Max-Age=0; path=/' + (domain ? '; domain=' + domain : '');
            });
        });
    }

    var STYLE =
        '#cc-banner{position:fixed;z-index:2147483000;left:16px;right:16px;bottom:16px;max-width:460px;margin:0 auto;' +
        'background:#0d1609;color:#e8ecdf;border:1px solid #2a3a1d;border-radius:18px;padding:18px 20px;' +
        'box-shadow:0 12px 40px rgba(0,0,0,.45);font:15px/1.5 system-ui,-apple-system,"Segoe UI",Roboto,Arial,sans-serif}' +
        '#cc-banner p{margin:0 0 14px}' +
        '#cc-banner a{color:#C5CDB6}' +
        '#cc-banner .cc-row{display:flex;gap:10px}' +
        '#cc-banner button{flex:1;cursor:pointer;font-family:inherit;font-size:15px;font-weight:600;line-height:1;padding:12px 14px;' +
        'border-radius:999px;border:1px solid #C5CDB6}' +
        '#cc-banner .cc-yes{background:#C5CDB6;color:#000702}' +
        '#cc-banner .cc-no{background:transparent;color:#C5CDB6}' +
        '#cc-banner button:focus-visible{outline:2px solid #fff;outline-offset:2px}';

    function privacyLink() {
        // The web app lives one folder down, in /app/.
        return location.pathname.indexOf('/app/') !== -1 ? '../privacy.html#analytics' : 'privacy.html#analytics';
    }

    function showBanner() {
        if (document.getElementById('cc-banner')) return;
        if (!document.getElementById('cc-style')) {
            var st = document.createElement('style');
            st.id = 'cc-style';
            st.textContent = STYLE;
            document.head.appendChild(st);
        }
        var box = document.createElement('div');
        box.id = 'cc-banner';
        box.setAttribute('role', 'dialog');
        box.setAttribute('aria-label', 'Cookie settings');
        box.innerHTML =
            '<p>May we count your visit with Google Analytics? It sets cookies and helps us see how many people ' +
            'use Challengor. Your challenges never leave your device. <a href="' + privacyLink() + '">Details</a></p>' +
            '<div class="cc-row"><button type="button" class="cc-no">Decline</button>' +
            '<button type="button" class="cc-yes">Accept</button></div>';
        document.body.appendChild(box);
        box.querySelector('.cc-yes').addEventListener('click', function () {
            store('granted');
            box.remove();
            loadAnalytics();
        });
        box.querySelector('.cc-no').addEventListener('click', function () {
            store('denied');
            box.remove();
            if (loaded) gtag('consent', 'update', { analytics_storage: 'denied' });
            clearAnalyticsCookies();
        });
    }

    function start() {
        var choice = stored();
        if (choice === 'granted') loadAnalytics();
        else if (choice !== 'denied') showBanner();
        document.addEventListener('click', function (e) {
            var link = e.target.closest && e.target.closest('[data-consent-open]');
            if (!link) return;
            e.preventDefault();
            showBanner();
        });
    }

    if (document.body) start();
    else document.addEventListener('DOMContentLoaded', start);
})();
