(() => {
  'use strict';

  window.handleAndroidBack = () => {
    const dialog = document.querySelector('dialog[open]');
    if (dialog) {
      dialog.close();
      return true;
    }
    const search = document.getElementById('search');
    if (search === document.activeElement || !document.getElementById('search-popover').hidden) {
      search.blur();
      return true;
    }
    if (location.hash && location.hash !== '#overview') {
      location.hash = 'overview';
      return true;
    }
    if (window.scrollY > 40) {
      window.scrollTo(0, 0);
      return true;
    }
    return false;
  };

  let pending;
  window.receiveAlertPermission = granted => {
    pending?.(granted ? 'granted' : 'denied');
    pending = null;
  };

  window.TrackerNotification = class {
    static get permission() {
      return window.PhoneAlerts?.isAllowed() ? 'granted' : 'default';
    }

    static requestPermission() {
      return new Promise(resolve => {
        if (pending || !window.PhoneAlerts) {
          resolve('denied');
          return;
        }
        pending = resolve;
        window.PhoneAlerts.request();
      });
    }

    constructor(title, { body }) {
      window.PhoneAlerts?.show(body);
    }
  };
})();
