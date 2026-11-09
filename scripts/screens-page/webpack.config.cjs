// Bundles jawata's screens for scripts/build-screens-page.sh. Run with the scratch folder as the working directory, which holds the entry and
// node_modules (the packed screens package, the chat's React and the bundler). The package ships compiled ES modules, so no TypeScript loader is needed.
'use strict';
const { resolve } = require('path');

module.exports = {
  mode: 'production',
  target: 'web',
  context: process.cwd(),
  entry: { screens: './entry.js' },
  output: { path: resolve(process.cwd(), 'out'), filename: '[name].js' },
  resolve: { extensions: ['.js'] },
  // a page has no `process`: the libraries' NODE_ENV checks are decided here, at build time
  optimization: { nodeEnv: 'production' },
  devtool: false,
  performance: { hints: false },
};
