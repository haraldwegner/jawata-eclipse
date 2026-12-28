// The screens' port for Eclipse (Sprint 28k, Amendment 3, Stage 25g), answered over the one bridge the SWT Browser gives.
//
// THE BRIDGE, two directions, both JSON text:
//   page to Java   bridge.call(op): runs `jawataHostCall(text)` on the user interface thread and returns its answer at once, or null.
//   Java to page   window.jawataHostDeliver(text) -> receive(message): {kind:'answer', ticket, ok, value|error}, {kind:'theme', ...}, or
//                  {kind:'focused'} when the view was focused, which the entry turns into a fresh reading of the screen.
//
// Every call but the theme is a ticket answered later, off the interface thread: a script run from inside the page's own call waits on that call
// and WebKit gives up after ten seconds. Only the theme is read at once, so a screen draws its first frame in the right colours.

/** The calls of the port this host answers today. A call in neither list is a mistake the node test names. */
export const ANSWERED = ['fieldStatus', 'fieldSetSilence', 'knowledgeStatus', 'experienceVerb', 'openDialog', 'saveDialog', 'seatsView', 'seatChange',
  'workflowView', 'brainsStatus', 'brainProbe', 'conversationBrains', 'conversationModels', 'brainConnect', 'seatConfigSave', 'seatConfigApply', 'resolutionStatus', 'theme'];

/** The calls of the port this host does not answer yet: each stage that brings a screen moves its calls to ANSWERED. */
export const NOT_YET = [
  // owner host
  'readDocument', 'writeDocument', 'version', 'startupProblem', 'setAutostartOnBoot', 'getQuitPromptContext', 'performQuitAction', 'editorTheme',
  'adapterInstall', 'ideUpdate', 'studioInstall',
  // owner manager
  'updateSettings', 'getDashboard', 'addProject', 'setProjectWorkspace', 'renameWorkspace', 'setWorkspaceMaxHeap',
  'setWorkspacePlansFolder', 'setWorkspaceDebuggable', 'deleteWorkspace', 'renameProject', 'deleteProject', 'startAllRuntimes', 'stopAllRuntimes',
  'reloadAllRuntimes', 'startWorkspaces', 'fleetStartRunning', 'deleteAllProjects', 'discoverWorkspaceProjects', 'scanFolderForProjects',
  'importWorkspaceProjects', 'permissionsView', 'savePermissions', 'redetectMcpClientPaths', 'downloadOrUpdateJawata', 'startRuntime',
  'stopRuntime', 'getRuntimeStatus', 'getServicesInventory', 'cleanLogs', 'cleanWorkspaces', 'cleanGeneratedData', 'probeServices',
  'deployToAgents', 'deploySeats', 'workspaceReadability', 'eclipseWorkspaces', 'forgetEclipseWorkspace', 'engineVersions',
  'editorUpdatePrompts', 'answerEditorUpdate', 'javaStatus', 'licenseStatus', 'languageVerticals', 'clangdCheck',
];

/** Applies the host's theme to the page; the screens' stylesheet reads these names. */
function applyTheme(theme) {
  const root = document.documentElement;
  root.dataset.theme = theme.theme;
  root.style.setProperty('--screen-background', theme.background);
  root.style.setProperty('--screen-foreground', theme.foreground);
  if (theme.accent) {
    // Eclipse's selection colour, as the chat's accent: ticked boxes, focus and chosen rows follow the workbench's theme
    root.style.setProperty('--screen-accent', theme.accent);
  }
  root.style.setProperty('--screen-font', theme.font);
  root.style.setProperty('--screen-font-size', theme.fontSize);
}

/**
 * @param {{ call(op: object): any }} bridge sends one op to Java and returns its parsed answer, or null
 * @returns {{ port: import('@jawata/screens').ScreensPort, receive(message: any): void }}
 */
export function createEclipsePort(bridge) {
  /** @type {Map<string, { resolve(value: any): void, reject(reason: Error): void }>} */
  const tickets = new Map();
  let nextTicket = 0;

  const ask = (call, args) => new Promise((resolve, reject) => {
    const ticket = `s${++nextTicket}`;
    tickets.set(ticket, { resolve, reject });
    bridge.call({ call, ticket, args });
  });

  const port = {
    fieldStatus: () => ask('fieldStatus', {}),
    fieldSetSilence: (silenced) => ask('fieldSetSilence', { silenced }),
    knowledgeStatus: () => ask('knowledgeStatus', {}),
    // the host keeps the list of store actions and asks the person before a destructive one; a no is answered { cancelled: true }
    experienceVerb: (verb, args) => ask('experienceVerb', { verb, args }),
    // the Seats and Workflow pages of Preferences: the host holds every change until the page's Apply and answers the seats as they would be
    seatsView: () => ask('seatsView', {}),
    seatChange: (seat, change) => ask('seatChange', { seat, change }),
    workflowView: () => ask('workflowView', {}),
    brainsStatus: (ids) => ask('brainsStatus', { ids }),
    brainProbe: (brain, model) => ask('brainProbe', { brain, model }),
    // the brains the chat runs on, and the models one brain's own session offers: asked only when the person opens the choice
    conversationBrains: () => ask('conversationBrains', {}),
    conversationModels: (brain) => ask('conversationModels', { brain }),
    // the engine's login command for one brain; Eclipse keeps no saved seat configurations, so save and apply answer a refusal in words
    brainConnect: (brain) => ask('brainConnect', { brain }),
    seatConfigSave: (name) => ask('seatConfigSave', { name }),
    seatConfigApply: (name) => ask('seatConfigApply', { name }),
    // the dependency state of the workspace's projects: one row, or engine not running
    resolutionStatus: () => ask('resolutionStatus', {}),
    openDialog: (options) => ask('openDialog', { options }),
    saveDialog: (options) => ask('saveDialog', { options }),
    theme() {
      const theme = bridge.call({ call: 'theme' });
      applyTheme(theme);
      return theme.theme;
    },
  };
  for (const name of NOT_YET) {
    port[name] = () => Promise.reject(new Error(`${name} is not answered by this version of the Eclipse plug-in.`));
  }

  function receive(message) {
    if (message.kind === 'theme') {
      applyTheme(message);
    } else if (message.kind === 'answer') {
      const waiting = tickets.get(message.ticket);
      if (waiting) {
        tickets.delete(message.ticket);
        if (message.ok) { waiting.resolve(message.value); } else { waiting.reject(new Error(message.error)); }
      }
    }
  }

  return { port, receive };
}
