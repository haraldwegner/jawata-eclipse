// jawata's screens for Eclipse (Sprint 28k, Amendment 3, Stage 25g): the entry scripts/build-screens-page.sh bundles. One page, the screen named after the #.
// Java is reached over the two functions the SWT Browser gives this page, nothing else:
//   window.jawataHostCall(text) -> text|null   defined by the Java side; answers at once
//   window.jawataHostDeliver(text)             defined here; Java calls it with each event for the page
// THE PAGE'S HANDLE (window.jawataScreensPage): { refresh }, which a focus of the view calls, and a test to ask the screen to re-read.
import { mountScreen } from '@jawata/screens';
import { createEclipsePort } from './host-adapter.js';

const root = document.getElementById('root');
if (!root) { throw new Error('the page has no root element'); }

const bridge = {
  call(op) {
    const answer = window.jawataHostCall(JSON.stringify(op));
    return answer === null || answer === undefined ? null : JSON.parse(answer);
  },
};

const early = [];
window.jawataHostDeliver = (text) => { early.push(JSON.parse(text)); };

function start() {
  const { port, receive } = createEclipsePort(bridge);
  // the view was focused: the screen reads again, as its own timer would; any other event is the port's
  const onEvent = (message) => {
    if (message.kind === 'focused') {
      void window.jawataScreensPage?.refresh();
    } else {
      receive(message);
    }
  };
  window.jawataScreensPage = mountScreen(root, port, decodeURIComponent(window.location.hash.slice(1)));
  window.jawataHostDeliver = (text) => { onEvent(JSON.parse(text)); };
  early.splice(0).forEach(onEvent);
}

if (window.jawataHostCall) {
  start();
} else {
  window.addEventListener('jawata-host-ready', start, { once: true });
}
