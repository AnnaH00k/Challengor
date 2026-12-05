// Google Analytics and Google Tag Manager for the website and the web app (/app/), following Google's consent message.
// The consent banner itself comes from AdSense (Privacy & messaging → European regulations), loaded by the
// adsbygoogle.js script on every page. It answers through the standard TCF API (__tcfapi):
//  - EU rules don't apply (outside the EEA, UK and Switzerland): Analytics loads.
//  - They apply: Analytics loads only once the visitor allowed storing data (purpose 1) for Google (vendor 755).
//    Withdrawing removes the Analytics cookies.
//  - No answer (ad blocker, script blocked): Analytics stays off.
// Any link with data-consent-open (footer "Cookie settings") opens Google's message again.
(function () {
    var GA_ID = 'G-9111JNCVNW';
    var GTM_ID = 'GTM-58V4X33V';
    var GOOGLE_VENDOR = 755;
    var TCF_WAIT_MS = 10000;
    var loaded = false;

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
        // Tag Manager: same consent as Analytics.
        window.dataLayer.push({ 'gtm.start': Date.now(), event: 'gtm.js' });
        var t = document.createElement('script');
        t.async = true;
        t.src = 'https://www.googletagmanager.com/gtm.js?id=' + GTM_ID;
        document.head.appendChild(t);
    }

    // Removes the Analytics cookies after someone withdraws who had agreed before.
    function stopAnalytics() {
        if (loaded) gtag('consent', 'update', { analytics_storage: 'denied' });
        var host = location.hostname;
        document.cookie.split(';').forEach(function (c) {
            var name = c.split('=')[0].trim();
            if (name.indexOf('_ga') !== 0) return;
            ['', host, '.' + host].forEach(function (domain) {
                document.cookie = name + '=; Max-Age=0; path=/' + (domain ? '; domain=' + domain : '');
            });
        });
    }

    function allowed(tc) {
        if (!tc.gdprApplies) return true;
        var purposes = (tc.purpose && tc.purpose.consents) || {};
        var vendors = (tc.vendor && tc.vendor.consents) || {};
        return !!purposes[1] && !!vendors[GOOGLE_VENDOR];
    }

    function listen() {
        window.__tcfapi('addEventListener', 2, function (tc, ok) {
            if (!ok || !tc) return;
            if (tc.eventStatus !== 'tcloaded' && tc.eventStatus !== 'useractioncomplete') return;
            if (allowed(tc)) loadAnalytics();
            else stopAnalytics();
        });
    }

    // Google's message loads after adsbygoogle.js, so __tcfapi shows up a little later.
    function waitForTcf(started) {
        if (typeof window.__tcfapi === 'function') return listen();
        if (Date.now() - started > TCF_WAIT_MS) return;
        setTimeout(function () { waitForTcf(started); }, 200);
    }

    function openSettings() {
        window.googlefc = window.googlefc || {};
        window.googlefc.callbackQueue = window.googlefc.callbackQueue || [];
        window.googlefc.callbackQueue.push(function () {
            if (window.googlefc.showRevocationMessage) window.googlefc.showRevocationMessage();
        });
    }

    function start() {
        waitForTcf(Date.now());
        document.addEventListener('click', function (e) {
            var link = e.target.closest && e.target.closest('[data-consent-open]');
            if (!link) return;
            e.preventDefault();
            openSettings();
        });
    }

    if (document.body) start();
    else document.addEventListener('DOMContentLoaded', start);
})();
