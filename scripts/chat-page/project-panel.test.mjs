// Tests for the project panel of the chat's page (plan 28k, Stage 25p, step S6.2): a panel page of the role project mounts the project page
// (ProjectPage from @jawata/project-view) on a proxy source, and the core page gives that role its own bridge, not a chat-view port.
// Run from the repository root: node --test scripts/chat-page/project-panel.test.mjs
//
// As in core-lifetime.test.mjs, entry.js runs against stubs: the bare imports ('@jawata/chat-view', '@jawata/chat-core', '@jawata/chat-core/view',
// '@jawata/project-view', 'react', 'react-dom/client') and entry.js's two relative modules are answered by a node module hook whose functions call
// the stub on globalThis.__stub. The page's globals (window, document, location) are fakes set before each import, and each import carries its
// own query string so that every scenario gets a fresh copy of entry.js.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { register } from 'node:module';
import path from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url));
const entryUrl = pathToFileURL(path.join(here, 'entry.js')).href;

const stubSources = {
  '@jawata/chat-view': 'export const mountChatView = (...a) => globalThis.__stub.mountChatView(...a);',
  '@jawata/chat-core/view': 'export const VIEW_CONTRACT_VERSION = 99;',
  '@jawata/chat-core': 'export const createChat = (...a) => globalThis.__stub.createChat(...a); export const createInProcessLink = (...a) => globalThis.__stub.createInProcessLink(...a);',
  '@jawata/project-view': 'export const ProjectPage = globalThis.__stub.ProjectPage; export const createProjectSource = (...a) => globalThis.__stub.createProjectSource(...a); export const createProjectBridge = (...a) => globalThis.__stub.createProjectBridge(...a); export const createProxySource = (...a) => globalThis.__stub.createProxySource(...a);',
  'react': 'export const createElement = (...a) => globalThis.__stub.createElement(...a);',
  'react-dom/client': 'export const createRoot = (...a) => globalThis.__stub.createRoot(...a);',
  './host-adapter.js': 'export const createEclipseHost = (...a) => globalThis.__stub.createEclipseHost(...a);',
  './commands.js': 'export const chatCommands = (...a) => globalThis.__stub.chatCommands(...a); export const commandQueue = (...a) => globalThis.__stub.commandQueue(...a);',
};

register('data:text/javascript,' + encodeURIComponent(`
const sources = ${JSON.stringify(stubSources)};
const bareSpecifiers = ['react', 'react-dom/client'];
export async function resolve(specifier, context, nextResolve) {
  const bare = specifier.startsWith('@jawata/') || bareSpecifiers.includes(specifier);
  const ofEntry = specifier.startsWith('./') && (context.parentURL ?? '').includes('/chat-page/entry.js');
  if ((bare || ofEntry) && sources[specifier]) {
    return { url: 'data:text/javascript,' + encodeURIComponent(sources[specifier]), shortCircuit: true };
  }
  return nextResolve(specifier, context);
}`));

let scenarios = 0;

/**
 * Sets the page's globals and the stubs, imports a fresh copy of entry.js and gives back everything the test looks at.
 * @param {string} search the page's query string: '' for the core's page, '?role=project' for the project panel page
 */
async function pageAt(search) {
  const calls = [];
  const windowListeners = {};
  const documentListeners = {};
  const window = {
    answers: {},
    addEventListener(type, handler) { (windowListeners[type] ??= []).push(handler); },
    jawataHostCall(text) {
      const op = JSON.parse(text);
      calls.push(op);
      if (op.op === 'theme') { return JSON.stringify({ css: '' }); }
      if (op.op === 'config') { return JSON.stringify({ agents: {}, cwd: '/' }); }
      if (op.op === 'clipboardPicture') { return JSON.stringify(window.picture); }
      if (op.op in window.answers) { const answer = window.answers[op.op]; return answer === null ? null : JSON.stringify(answer); }
      return null;
    },
    picture: { mimeType: 'image/png', data: 'AAAA' },
  };
  const element = () => ({ style: {}, textContent: '', id: '', appendChild() {} });
  globalThis.window = window;
  globalThis.location = { search };
  globalThis.document = {
    getElementById: () => element(),
    createElement: element,
    head: { appendChild() {} },
    addEventListener(type, handler) { (documentListeners[type] ??= []).push(handler); },
  };

  const seen = {
    mounted: [], chats: [], attachedPanels: [], panelsClosed: [], disposed: 0, attached: 0, links: [],
    ProjectPage: { name: 'ProjectPage' }, roots: [], proxies: [], projectSourceDeps: [], bridges: [],
    requests: [], updateListeners: [], prompts: [], promptFails: false,
  };
  globalThis.__stub = {
    ProjectPage: seen.ProjectPage,
    mountChatView(container, page, role) { seen.mounted.push({ page, role }); return { dispose() {} }; },
    createChat() {
      const chat = {
        flow: {},
        sessions: {
          request(method, params) { seen.requests.push([method, params]); return Promise.resolve('answer'); },
          isConnected() { return true; },
          getActiveSessionId() { return 's1'; },
        },
        onSessionUpdate(listener) { seen.updateListeners.push(listener); return () => {}; },
        controller: {
          attach() { seen.attached += 1; return { dispose() {} }; },
          attachPanel(port) { seen.attachedPanels.push(port); port.onDispose(() => { seen.panelsClosed.push(port); }); return { dispose() {} }; },
          handle() {},
          snapshot: () => ({ session: null }),
          sendPrompt(text) { seen.prompts.push(text); return seen.promptFails ? Promise.reject(new Error('no session')) : Promise.resolve(); },
        },
        dispose() { seen.disposed += 1; },
      };
      seen.chats.push(chat);
      return chat;
    },
    createInProcessLink() {
      const heard = [];
      const link = { port: { name: 'main port' }, page: { send() {}, onMessage(handler) { heard.push(handler); return { dispose() {} }; } }, deliver() {} };
      seen.links.push(link);
      return link;
    },
    createEclipseHost() { return { ports: {}, receive() {} }; },
    chatCommands() { return {}; },
    commandQueue() { return () => {}; },
    createElement(type, props) { return { type, props }; },
    createRoot(container) {
      const root = { container, rendered: [], render(element) { root.rendered.push(element); } };
      seen.roots.push(root);
      return root;
    },
    createProxySource(post) {
      const proxy = { post, source: { name: 'proxy source' }, received: [], receive(message) { proxy.received.push(message); } };
      seen.proxies.push(proxy);
      return { source: proxy.source, receive: proxy.receive };
    },
    createProjectSource(deps) {
      seen.projectSourceDeps.push(deps);
      return { name: 'project source' };
    },
    createProjectBridge(source, post) {
      const bridge = { source, post, handled: [], disposed: 0, handle(intent) { bridge.handled.push(intent); }, dispose() { bridge.disposed += 1; } };
      seen.bridges.push(bridge);
      return { handle: bridge.handle, dispose: bridge.dispose };
    },
  };

  scenarios += 1;
  await import(`${entryUrl}?scenario=${scenarios}`);
  const deliver = (message) => window.jawataHostDeliver(JSON.stringify(message));
  return { window, calls, seen, windowListeners, documentListeners, deliver };
}

const flush = () => new Promise(resolve => setTimeout(resolve, 0));

test('a panel page of the role project renders ProjectPage on the proxy\'s source through createRoot and calls mountChatView never', async () => {
  const page = await pageAt('?role=project');
  assert.equal(page.seen.roots.length, 1, 'the page makes one root');
  assert.equal(page.seen.roots[0].rendered.length, 1, 'and renders one element into it');
  const element = page.seen.roots[0].rendered[0];
  assert.equal(element.type, page.seen.ProjectPage, 'the element is ProjectPage');
  assert.equal(element.props.source, page.seen.proxies[0].source, 'on the source of the proxy');
  assert.equal(page.seen.mounted.length, 0, 'mountChatView is never called for the project role');
});

test('a panel page of the role project answers panelReady with role project, creates no core and sets no window.jawataChatPage', async () => {
  const page = await pageAt('?role=project');
  assert.deepEqual(page.calls.filter(call => call.op === 'panelReady'), [{ op: 'panelReady', role: 'project' }]);
  assert.equal(page.seen.chats.length, 0, 'a panel page has no core');
  assert.equal(page.window.jawataChatPage, undefined, 'and sets no window.jawataChatPage');
});

test('the proxy\'s post of a snapshot, a command and a prompt reaches Java as fromPanel with role project and that message as the intent', async () => {
  const page = await pageAt('?role=project');
  const post = page.seen.proxies[0].post;
  const messages = [{ type: 'snapshot' }, { type: 'command', id: 3, command: 'refresh' }, { type: 'prompt', text: 'hello' }];
  messages.forEach(message => post(message));
  assert.deepEqual(page.calls.filter(call => call.op === 'fromPanel'), messages.map(intent => ({ op: 'fromPanel', role: 'project', intent })));
});

test('the proxy\'s post of open reaches Java as openPath with the path and sends no fromPanel', async () => {
  const page = await pageAt('?role=project');
  page.seen.proxies[0].post({ type: 'open', path: '/p/plan.md' });
  assert.deepEqual(page.calls.filter(call => call.op === 'openPath'), [{ op: 'openPath', path: '/p/plan.md' }]);
  assert.deepEqual(page.calls.filter(call => call.op === 'fromPanel'), [], 'no fromPanel');
});

test('the proxy\'s post of choosePlansFolder with id 7 reaches Java as choosePlansFolder and the page is answered with chosen id 7 and path null', async () => {
  const page = await pageAt('?role=project');
  page.seen.proxies[0].post({ type: 'choosePlansFolder', id: 7 });
  await flush();
  assert.deepEqual(page.calls.filter(call => call.op === 'choosePlansFolder'), [{ op: 'choosePlansFolder' }]);
  assert.deepEqual(page.seen.proxies[0].received, [{ type: 'chosen', id: 7, path: null }]);
});

test('the proxy\'s post of chooseFile with id 8 and a title reaches Java as chooseFile with that title; the page gets the path Java answers, or null when Java cancels', async () => {
  const answered = await pageAt('?role=project');
  answered.window.answers.chooseFile = { path: '/p/a.md' };
  answered.seen.proxies[0].post({ type: 'chooseFile', id: 8, title: 'Pick a document' });
  await flush();
  assert.deepEqual(answered.calls.filter(call => call.op === 'chooseFile'), [{ op: 'chooseFile', title: 'Pick a document' }]);
  assert.deepEqual(answered.seen.proxies[0].received, [{ type: 'chosen', id: 8, path: '/p/a.md' }]);

  const cancelled = await pageAt('?role=project');
  cancelled.window.answers.chooseFile = null;
  cancelled.seen.proxies[0].post({ type: 'chooseFile', id: 8, title: 'Pick a document' });
  await flush();
  assert.deepEqual(cancelled.seen.proxies[0].received, [{ type: 'chosen', id: 8, path: null }], 'a cancelled choice answers path null');
});

test('a {kind:\'view\'} message delivered to the project panel page reaches the proxy\'s receive with the inner message', async () => {
  const page = await pageAt('?role=project');
  page.deliver({ kind: 'view', message: { type: 'changed' } });
  assert.deepEqual(page.seen.proxies[0].received, [{ type: 'changed' }]);
});

test('the core page\'s panelOpen for role project calls createProjectBridge and never attachPanel, while panelOpen for chat, agents and side still call attachPanel', async () => {
  const page = await pageAt('');
  page.deliver({ kind: 'panelOpen', role: 'project' });
  assert.equal(page.seen.bridges.length, 1, 'the project role gets a bridge');
  assert.equal(page.seen.attachedPanels.length, 0, 'and no chat-view port');

  for (const role of ['chat', 'agents', 'side']) { page.deliver({ kind: 'panelOpen', role }); }
  assert.equal(page.seen.attachedPanels.length, 3, 'the other roles still attach');
  assert.equal(page.seen.bridges.length, 1, 'and make no bridge');
});

test('the core page\'s panelIntent for role project reaches the bridge\'s handle, and the bridge\'s post reaches Java as toPanel with role project', async () => {
  const page = await pageAt('');
  page.deliver({ kind: 'panelOpen', role: 'project' });
  const intent = { type: 'snapshot' };
  page.deliver({ kind: 'panelIntent', role: 'project', intent });
  assert.deepEqual(page.seen.bridges[0].handled, [intent]);

  const message = { type: 'changed' };
  page.seen.bridges[0].post(message);
  assert.deepEqual(page.calls.filter(call => call.op === 'toPanel'), [{ op: 'toPanel', role: 'project', message }]);
});

test('the core page\'s panelClosed for role project disposes that bridge once and does not dispose the core', async () => {
  const page = await pageAt('');
  page.deliver({ kind: 'panelOpen', role: 'project' });
  page.deliver({ kind: 'panelClosed', role: 'project' });
  assert.equal(page.seen.bridges[0].disposed, 1, 'the bridge is disposed once');
  assert.equal(page.seen.disposed, 0, 'and the core is not disposed');
});

test('the core page makes createProjectSource once for two project openings, and its deps are the chat\'s', async () => {
  const page = await pageAt('');
  page.deliver({ kind: 'panelOpen', role: 'project' });
  page.deliver({ kind: 'panelClosed', role: 'project' });
  page.deliver({ kind: 'panelOpen', role: 'project' });
  assert.equal(page.seen.projectSourceDeps.length, 1, 'one source for the core');
  assert.equal(page.seen.bridges.length, 2, 'two bridges, one per opening');

  const deps = page.seen.projectSourceDeps[0];
  deps.request('list', { all: true });
  assert.deepEqual(page.seen.requests, [['list', { all: true }]], 'request reaches chat.sessions.request');
  assert.equal(deps.isConnected(), true, 'isConnected reaches chat.sessions.isConnected');
  assert.equal(deps.activeSessionId(), 's1', 'activeSessionId reaches chat.sessions.getActiveSessionId');
  const listener = () => {};
  deps.onSessionUpdate(listener);
  assert.deepEqual(page.seen.updateListeners, [listener], 'onSessionUpdate reaches chat.onSessionUpdate');
  deps.prompt('a prompt');
  assert.deepEqual(page.seen.prompts, ['a prompt'], 'prompt reaches chat.controller.sendPrompt');
});

test('a prompt that the chat refuses is sent to Java as log with a message starting ERROR a prompt the person sent failed', async () => {
  const page = await pageAt('');
  page.deliver({ kind: 'panelOpen', role: 'project' });
  page.seen.promptFails = true;
  page.seen.projectSourceDeps[0].prompt('a prompt');
  await flush();
  const logs = page.calls.filter(call => call.op === 'log');
  assert.equal(logs.length, 1, 'one log line');
  assert.ok(logs[0].message.startsWith('ERROR a prompt the person sent failed'), `the log says what failed: ${logs[0].message}`);
});
