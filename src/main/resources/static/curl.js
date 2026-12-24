'use strict';

/**
 * Reads a cURL command as copied from Postman or a browser (bash or Windows cmd format).
 * Returns { url, method, headers, notes } or throws an Error whose message can be shown to the user.
 * Messages never contain header values.
 */
const parseCurl = (() => {
  const SHORT_WITH_VALUE = 'HXuAbedFomxEwTcCKrzDUyYQtP';
  const LONG_NAMES = { H: 'header', X: 'request', u: 'user', A: 'user-agent', b: 'cookie', e: 'referer', d: 'data', F: 'form', I: 'head', G: 'get', k: 'insecure' };
  const LONG_WITH_VALUE = new Set(['header', 'request', 'url', 'user', 'user-agent', 'cookie', 'referer', 'data',
    'data-raw', 'data-binary', 'data-ascii', 'data-urlencode', 'json', 'form', 'form-string', 'oauth2-bearer', 'output',
    'max-time', 'connect-timeout', 'proxy', 'proxy-user', 'cacert', 'capath', 'cert', 'cert-type', 'key', 'key-type',
    'pass', 'write-out', 'retry', 'retry-delay', 'retry-max-time', 'upload-file', 'resolve', 'connect-to', 'cookie-jar',
    'config', 'range', 'ciphers', 'interface', 'max-redirs', 'limit-rate', 'tls-max', 'time-cond', 'dump-header']);
  const BODY = new Set(['data', 'data-raw', 'data-binary', 'data-ascii', 'data-urlencode', 'json', 'form', 'form-string', 'upload-file']);

  // Set by the HTTP client, only useful to a browser, or able to turn a normal answer into an unreadable or 304 one.
  const SKIPPED = /^(host|connection|content-length|expect|upgrade|accept-encoding|if-none-match|if-modified-since|upgrade-insecure-requests|priority|sec-.*)$/i;

  /** Splits the command into words the way a shell does. */
  function split(text) {
    if (/\^\r?\n|\^"/.test(text)) { // Windows cmd: ^ escapes the next character
      text = text.replace(/\^\r?\n/g, ' ').replace(/\^([^])/g, '$1');
    }
    text = text.replace(/`\r?\n/g, ' '); // PowerShell line continuation
    const words = [];
    let word = null; // null between words, so that '' still counts as a word
    let i = 0;
    while (i < text.length) {
      const c = text[i];
      if (/\s/.test(c)) {
        if (word !== null) words.push(word);
        word = null;
        i++;
      } else if (c === '\\') {
        const newline = /^\\\r?\n/.exec(text.slice(i, i + 3));
        if (newline) {
          i += newline[0].length;
        } else {
          word = (word ?? '') + (text[i + 1] ?? '');
          i += 2;
        }
      } else if (c === "'" || c === '"' || (c === '$' && text[i + 1] === "'")) {
        const kind = c === '$' ? '$' : c;
        const quote = c === '"' ? '"' : "'";
        i += kind === '$' ? 2 : 1;
        word ??= '';
        while (text[i] !== quote) {
          if (i >= text.length) throw new Error('The command looks cut off: a quote is never closed. Copy all of it and paste again.');
          if (text[i] === '\\' && kind === '$') {
            const [raw, value] = ansiEscape(text.slice(i));
            word += value;
            i += raw.length;
          } else if (text[i] === '\\' && kind === '"' && '"\\$`\n'.includes(text[i + 1])) {
            word += text[i + 1] === '\n' ? '' : text[i + 1];
            i += 2;
          } else {
            word += text[i++];
          }
        }
        i++;
      } else {
        word = (word ?? '') + c;
        i++;
      }
    }
    if (word !== null) words.push(word);
    return words;
  }

  function ansiEscape(text) {
    const code = /^\\(?:x([0-9a-f]{1,2})|u([0-9a-f]{1,4}))/i.exec(text);
    if (code) return [code[0], String.fromCharCode(parseInt(code[1] ?? code[2], 16))];
    const c = text[1] ?? '';
    return ['\\' + c, { n: '\n', r: '\r', t: '\t' }[c] ?? c];
  }

  const base64 = text => btoa(String.fromCharCode(...new TextEncoder().encode(text)));

  /** Yields [option, value] pairs; the option is null for a plain argument such as the URL. */
  function* options(words) {
    for (let i = 0; i < words.length; i++) {
      const word = words[i];
      if (['|', '>', '>>', ';', '&&'].includes(word)) return;
      if (word.startsWith('--') && word.length > 2) {
        const name = word.slice(2);
        yield [name, LONG_WITH_VALUE.has(name) ? words[++i] ?? '' : ''];
      } else if (word.startsWith('-') && word.length > 1) {
        for (let j = 1; j < word.length; j++) { // several can share one dash, as in -sSL
          const name = LONG_NAMES[word[j]] ?? word[j];
          if (SHORT_WITH_VALUE.includes(word[j])) {
            yield [name, word.slice(j + 1) || (words[++i] ?? '')];
            break;
          }
          yield [name, ''];
        }
      } else {
        yield [null, word];
      }
    }
  }

  return function parse(text) {
    const words = split(text.trim());
    if (!/^curl(\.exe)?$/i.test(words[0] ?? '')) throw new Error('This is not a cURL command. It should start with "curl".');

    const headers = new Map(); // lower-case name -> [name, value]
    const setHeader = (name, value) => headers.set(name.toLowerCase(), [name, value]);
    const body = [];
    const notes = [];
    let address = null;
    let method = null;
    let asQuery = false;
    let hasBody = false;

    for (const [option, value] of options(words.slice(1))) {
      if (option === null || option === 'url') {
        address ??= value;
      } else if (option === 'header') {
        const colon = value.indexOf(':');
        if (colon > 0 && value.slice(colon + 1).trim()) setHeader(value.slice(0, colon).trim(), value.slice(colon + 1).trim());
      } else if (option === 'request') {
        method = value.toUpperCase();
      } else if (option === 'head') {
        method ??= 'HEAD';
      } else if (option === 'get') {
        asQuery = true;
      } else if (option === 'user') {
        setHeader('Authorization', `Basic ${base64(value)}`);
      } else if (option === 'oauth2-bearer') {
        setHeader('Authorization', `Bearer ${value}`);
      } else if (option === 'user-agent' && value) {
        setHeader('User-Agent', value);
      } else if (option === 'referer' && value) {
        setHeader('Referer', value);
      } else if (option === 'cookie' && value.includes('=')) {
        setHeader('Cookie', value);
      } else if (option === 'insecure') {
        notes.push('The -k option was ignored: PulseWatch always verifies certificates.');
      } else if (BODY.has(option)) {
        hasBody = true;
        if (value) body.push(value);
      }
    }

    if (!address) throw new Error('No URL was found in this command.');
    method ??= hasBody && !asQuery ? 'POST' : 'GET';
    if (method !== 'GET' && method !== 'HEAD') {
      throw new Error(`This command sends a ${method} request. PulseWatch only sends GET and HEAD, because repeating a ${method} every minute could change data.`);
    }
    if (body.length > 0 && !asQuery) notes.push('The request body was left out: PulseWatch does not send one.');

    if (address.includes('{{')) throw new Error('The URL still contains a Postman variable such as {{baseUrl}}. Replace it with the real address first.');
    if (!/^[a-z][a-z0-9+.-]*:\/\//i.test(address)) {
      address = `https://${address}`;
      notes.push('The URL had no http:// or https://, so https:// was added.');
    }
    let url;
    try {
      url = new URL(address);
    } catch {
      throw new Error('The URL in this command is not valid.');
    }
    if (asQuery && body.length > 0) url.search += (url.search ? '&' : '?') + body.join('&');
    if (url.username || url.password) {
      setHeader('Authorization', `Basic ${base64(`${decodeURIComponent(url.username)}:${decodeURIComponent(url.password)}`)}`);
      url.username = '';
      url.password = '';
    }
    url.hash = '';

    const kept = [...headers.values()].filter(([name]) => !SKIPPED.test(name));
    const variables = kept.filter(([, value]) => value.includes('{{')).map(([name]) => name);
    if (variables.length > 0) notes.push(`Replace the Postman variable in: ${variables.join(', ')}.`);

    return {
      // The server is stricter than browsers about these characters.
      url: url.href.replace(/[{}|\\^`"<> ]/g, encodeURIComponent),
      method,
      headers: kept,
      notes,
    };
  };
})();
