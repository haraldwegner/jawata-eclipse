// Tests for the lifetime of the chat's core in the page (plan 28k, Stage 25p, step S4): the core lives in the one role-less page that Java
// keeps hidden for the whole workbench session; a view that closes (a panel of any role, the chat's own included) never disposes it, and a page
// of a role (a panel page) has no core to dispose.
// Run from the repository root: node --test scripts/chat-page/core-lifetime.test.mjs
//
// How entry.js is run here: it is an ES module that does its work when it is imported, against the page's globals and bare imports. The bare
// imports ('@jawata/chat-view', '@jawata/chat-core', '@jawata/chat-core/view') and entry.js's two relative modules (./host-adapter.js,
// ./commands.js) are answered by a node module hook (module.register with a resolve hook): each is a small module whose functions call the
// stub the test holds on globalThis.__stub, so the page runs against stubs and nothing of jawata-chat is read. The page's own globals (window,
// document, location) are fakes the test sets before each import, and each import carries its own query string so that every scenario gets a
// fresh copy of entry.js.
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
export async function resolve(specifier, context, nextResolve) {
  const bare = specifier.startsWith('@jawata/') || ['react', 'react-dom/client'].includes(specifier);
  const ofEntry = specifier.startsWith('./') && (context.parentURL ?? '').includes('/chat-page/entry.js');
  if ((bare || ofEntry) && sources[specifier]) {
    return { url: 'data:text/javascript,' + encodeURIComponent(sources[specifier]), shortCircuit: true };
  }
  return nextResolve(specifier, context);
}`));

let scenarios = 0;

/**
 * Sets the page's globals and the stubs, imports a fresh copy of entry.js and gives back everything the test looks at.
 * @param {string} search the page's query string: '' for the core's page, '?role=chat' for the chat view's panel page
 */
async function pageAt(search) {
  const calls = [];
  const windowListeners = {};
  const documentListeners = {};
  const window = {
    addEventListener(type, handler) { (windowListeners[type] ??= []).push(handler); },
    jawataHostCall(text) {
      const op = JSON.parse(text);
      calls.push(op);
      if (op.op === 'theme') { return JSON.stringify({ css: '' }); }
      if (op.op === 'config') { return JSON.stringify({ agents: {}, cwd: '/' }); }
      if (op.op === 'clipboardPicture') { return JSON.stringify(window.picture); }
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

  const seen = { mounted: [], chats: [], attachedPanels: [], panelsClosed: [], disposed: 0, attached: 0, links: [] };
  globalThis.__stub = {
    mountChatView(container, page, role) { seen.mounted.push({ page, role }); return { dispose() {} }; },
    createChat() {
      const chat = {
        flow: {},
        sessions: { request() { return Promise.resolve(null); }, isConnected() { return false; }, getActiveSessionId() { return null; } },
        onSessionUpdate() { return () => {}; },
        controller: {
          sendPrompt() { return Promise.resolve(); },
          attach() { seen.attached += 1; return { dispose() {} }; },
          attachPanel(port) { seen.attachedPanels.push(port); port.onDispose(() => { seen.panelsClosed.push(port); }); return { dispose() {} }; },
          handle() {},
          snapshot: () => ({ session: null }),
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
    ProjectPage: { name: 'ProjectPage' },
    createElement(type, props) { return { type, props }; },
    createRoot() { return { render() {} }; },
    createProxySource() { return { source: {}, receive() {} }; },
    createProjectSource() { return {}; },
    createProjectBridge() { return { handle() {}, dispose() {} }; },
  };

  scenarios += 1;
  await import(`${entryUrl}?scenario=${scenarios}`);
  const deliver = (message) => window.jawataHostDeliver(JSON.stringify(message));
  return { window, calls, seen, windowListeners, documentListeners, deliver };
}

test('the core page: a panelOpen and a panelClosed for the role chat run the port\'s close handlers and do not dispose the core', async () => {
  const page = await pageAt('');
  assert.equal(page.seen.chats.length, 1, 'the role-less page creates the core');
  assert.equal(page.seen.attached, 1, 'and attaches the in-process link as its one main port');

  page.deliver({ kind: 'panelOpen', role: 'chat' });
  assert.equal(page.seen.attachedPanels.length, 1, 'the chat joins the core as a panel');
  assert.deepEqual(page.seen.panelsClosed, [], 'and has not been closed yet');

  page.deliver({ kind: 'panelClosed', role: 'chat' });
  assert.equal(page.seen.panelsClosed.length, 1, 'the panel\'s close handlers ran');
  assert.equal(page.seen.panelsClosed[0], page.seen.attachedPanels[0], 'for the port that joined');
  assert.equal(page.seen.disposed, 0, 'and the core was not disposed: a view closing does not end it');
});

test('the core page: a panelClosed for any other role does not dispose the core either', async () => {
  const page = await pageAt('');
  for (const role of ['agents', 'side', 'project']) {
    page.deliver({ kind: 'panelOpen', role });
    page.deliver({ kind: 'panelClosed', role });
  }
  assert.equal(page.seen.panelsClosed.length, 2, 'each panel that attaches was closed; the project role has no attached port');
  assert.equal(page.seen.disposed, 0, 'and the core stands');
});

test('the core page: its unload disposes the core, once: that is the workbench closing', async () => {
  const page = await pageAt('');
  assert.equal(page.windowListeners.unload?.length, 1, 'the core page listens for its unload');
  page.windowListeners.unload.forEach(handler => handler());
  assert.equal(page.seen.disposed, 1, 'the core was disposed by the unload');
  assert.equal(page.seen.disposed, page.seen.chats.length, 'the one core that was created');
});

test('the core page keeps window.jawataChatPage = { contract, chat, link }', async () => {
  const page = await pageAt('');
  assert.equal(page.window.jawataChatPage.contract, 99);
  assert.equal(page.window.jawataChatPage.chat, page.seen.chats[0]);
  assert.equal(page.window.jawataChatPage.link, page.seen.links[0]);
});

test('a panel page of the role chat answers panelReady with role chat and creates no core', async () => {
  const page = await pageAt('?role=chat');
  assert.deepEqual(page.calls.filter(call => call.op === 'panelReady'), [{ op: 'panelReady', role: 'chat' }]);
  assert.equal(page.seen.chats.length, 0, 'a panel page has no core');
  assert.equal(page.seen.mounted.length, 1, 'it draws the view');
  assert.equal(page.seen.mounted[0].role, 'chat', 'in the role chat, which is the chat\'s main view');
});

test('a panel page of the role chat sends the person\'s intents as fromPanel with role chat', async () => {
  const page = await pageAt('?role=chat');
  const intent = { type: 'sendPrompt', text: 'hello' };
  page.seen.mounted[0].page.send(intent);
  assert.deepEqual(page.calls.filter(call => call.op === 'fromPanel'), [{ op: 'fromPanel', role: 'chat', intent }]);
});

test('a panel page of the role chat keeps window.jawataChatPage = { contract, link } with a link whose page takes more than one listener', async () => {
  const page = await pageAt('?role=chat');
  const handle = page.window.jawataChatPage;
  assert.ok(handle, 'the handle is there');
  assert.equal(handle.contract, 99);
  assert.equal('chat' in handle, false, 'a panel page holds no chat');
  assert.equal(typeof handle.link.page.onMessage, 'function');
  assert.equal(typeof handle.link.deliver, 'function');

  const first = [];
  const second = [];
  handle.link.page.onMessage(message => first.push(message.type));
  handle.link.page.onMessage(message => second.push(message.type));
  page.deliver({ kind: 'view', message: { type: 'file-attached' } });
  assert.deepEqual(first, ['file-attached'], 'the first listener hears what the core tells the view');
  assert.deepEqual(second, ['file-attached'], 'and so does the second');

  const viewHeard = [];
  page.seen.mounted[0].page.onMessage(message => viewHeard.push(message.type));
  page.deliver({ kind: 'view', message: { type: 'snapshot' } });
  assert.deepEqual(viewHeard, ['snapshot'], 'the view\'s own listener hears it too');
  assert.deepEqual(first, ['file-attached', 'snapshot']);

  handle.link.deliver({ type: 'attachPasted', name: 'a.png' });
  assert.deepEqual(page.calls.filter(call => call.op === 'fromPanel').at(-1), { op: 'fromPanel', role: 'chat', intent: { type: 'attachPasted', name: 'a.png' } });
});

test('a panel page of the role chat: its unload disposes nothing', async () => {
  const page = await pageAt('?role=chat');
  (page.windowListeners.unload ?? []).forEach(handler => handler());
  assert.equal(page.seen.disposed, 0);
  assert.equal(page.seen.chats.length, 0, 'no core was ever created for it to dispose');
});

test('a panel page of the role chat reads the clipboard after Ctrl+V in the field when the page got no picture, and sends it as attachPasted', async () => {
  const page = await pageAt('?role=chat');
  assert.ok(page.documentListeners.keydown?.length, 'the page listens for the keys');
  page.documentListeners.keydown.forEach(handler => handler({ ctrlKey: true, metaKey: false, key: 'v', target: { tagName: 'TEXTAREA' } }));
  await new Promise(resolve => setTimeout(resolve, 250));
  assert.equal(page.calls.filter(call => call.op === 'clipboardPicture').length, 1, 'Java was asked for the picture');
  assert.deepEqual(page.calls.filter(call => call.op === 'fromPanel').at(-1),
    { op: 'fromPanel', role: 'chat', intent: { type: 'attachPasted', name: 'screenshot.png', mimeType: 'image/png', data: 'AAAA' } });
});

test('a panel page of the role agents does not read the clipboard: only the chat has a field to paste into', async () => {
  const page = await pageAt('?role=agents');
  assert.equal(page.documentListeners.keydown, undefined, 'no paste handling on Agent Control');
});
