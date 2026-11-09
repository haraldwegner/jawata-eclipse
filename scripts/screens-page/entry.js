// jawata's screens for Eclipse (Sprint 28k, Amendment 3, Stage 25g): the entry scripts/build-screens-page.sh bundles. One page, the screen named after the #.
// Java is reached over the two functions the SWT Browser gives this page, nothing else:
//   window.jawataHostCall(text) -> text|null   defined by the Java side; answers at once
//   window.jawataHostDeliver(text)             defined here; Java calls it with each event for the page
// THE PAGE'S HANDLE (window.jawataScreensPage): { refresh }, for a test to ask the screen to re-read as its timer does.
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
  window.jawataHostDeliver = (text) => { receive(JSON.parse(text)); };
  early.splice(0).forEach(receive);
  window.jawataScreensPage = mountScreen(root, port, decodeURIComponent(window.location.hash.slice(1)));
}

if (window.jawataHostCall) {
  start();
} else {
  window.addEventListener('jawata-host-ready', start, { once: true });
}
