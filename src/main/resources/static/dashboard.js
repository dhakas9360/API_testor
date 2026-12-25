'use strict';

const API = '/api/v1';
const REFRESH_MS = 5000;
const CHECKS_SHOWN = 30;

const $ = selector => document.querySelector(selector);
const form = $('#register');
const rows = new Map(); // monitor id -> its <li>, kept between refreshes so focus and open rows survive
let latestRefresh = 0;
let editingId = null; // set while the form edits an API instead of adding one

async function getJson(path) {
  const response = await fetch(API + path);
  goToLoginIfNeeded(response);
  if (!response.ok) throw new Error(`${path} returned ${response.status}`);
  return response.json();
}

async function refresh() {
  const current = ++latestRefresh;
  try {
    const [monitors, openIncidents, incidents, plan] = await Promise.all([
      getJson('/monitors'), getJson('/incidents?openOnly=true&limit=500'), getJson('/incidents?limit=20'),
      getJson('/plan')]);
    const checks = await Promise.all(
      monitors.map(monitor => getJson(`/monitors/${monitor.id}/checks?limit=${CHECKS_SHOWN}`)));
    if (current !== latestRefresh) return; // a newer refresh has started
    const down = new Set(openIncidents.map(incident => incident.monitorId));
    renderMonitors(monitors, checks, down);
    renderIncidents(incidents, new Map(monitors.map(monitor => [monitor.id, monitor.name])));
    renderSummary(monitors.length, down.size);
    renderPlan(plan);
    $('#connection').hidden = true;
  } catch (error) {
    console.error(error);
    if (current === latestRefresh) $('#connection').hidden = false;
  }
}

function renderSummary(total, down) {
  const text = total === 0 ? 'No APIs yet'
    : down === 0 ? `Watching ${total} ${total === 1 ? 'API' : 'APIs'}, none down`
    : `${down} of ${total} ${total === 1 ? 'API' : 'APIs'} down`;
  if ($('#summary').textContent !== text) $('#summary').textContent = text;
  document.title = down ? `(${down} down) PulseWatch` : 'PulseWatch';
}

function renderPlan({ name, monitors, monitorLimit, proEndsAt }) {
  $('#plan').hidden = monitorLimit === null;
  $('#plan').textContent = planText(name, monitors, monitorLimit);
  $('#payment-problem').hidden = !proEndsAt;
  if (proEndsAt) {
    const end = new Date(proEndsAt).toLocaleDateString(undefined, { dateStyle: 'long' });
    $('#payment-problem').textContent = `Payments for Pro have stopped, so it ends on ${end} unless you pay before then. `
      + 'After that, only as many APIs as Free includes are checked. Nothing is deleted.';
  }
  showOffer(name, proEndsAt);
}

function planText(name, monitors, limit) {
  if (monitors > limit) {
    return `${name} plan: ${limit} of your ${monitors} APIs can be checked at a time. The others are paused, and nothing was deleted.`;
  }
  return `${name} plan: ${monitors} of ${limit} APIs used.` + (monitors === limit ? ' Delete one to add another.' : '');
}

function stateOf(monitor, checks, isDown) {
  if (!monitor.enabled) return ['paused', 'Paused'];
  if (isDown) return ['down', 'Down'];
  if (checks.length === 0) return ['waiting', 'Waiting'];
  return checks[0].successful ? ['up', 'Up'] : ['failing', 'Failing'];
}

function renderMonitors(monitors, allChecks, down) {
  $('#no-monitors').hidden = monitors.length > 0;
  const ids = new Set(monitors.map(monitor => monitor.id));
  for (const [id, row] of rows) {
    if (!ids.has(id)) {
      row.remove();
      rows.delete(id);
    }
  }
  monitors.forEach((monitor, index) => {
    const checks = allChecks[index];
    if (!rows.has(monitor.id)) rows.set(monitor.id, createRow());
    const row = rows.get(monitor.id);
    row.monitor = monitor;
    row.querySelector('.name').textContent = monitor.name;
    row.querySelector('.url').textContent = `${monitor.method} ${monitor.url}`;
    row.querySelector('.url').title = monitor.url;
    row.querySelector('.pause').textContent = monitor.enabled ? 'Pause' : 'Resume';
    row.querySelector('.problem').textContent = monitor.enabled ? problemOf(monitor, checks[0]) : '';

    const [stateClass, stateText] = stateOf(monitor, checks, down.has(monitor.id));
    const state = row.querySelector('.state');
    state.className = `state ${stateClass}`;
    state.textContent = stateText;

    // Oldest on the left, newest on the right.
    const bars = Array.from({ length: CHECKS_SHOWN }, (_, i) => {
      const check = checks[CHECKS_SHOWN - 1 - i];
      const bar = document.createElement('i');
      if (check) {
        bar.className = check.successful ? 'ok' : 'bad';
        bar.title = `${time(check.checkedAt)}: ${check.error ?? `${check.latencyMs} ms`}`;
      }
      return bar;
    });
    row.querySelector('.strip').replaceChildren(...bars);

    const last = row.querySelector('.last');
    if (checks.length > 0) {
      const latency = document.createElement('b');
      latency.textContent = checks[0].successful ? `${checks[0].latencyMs} ms` : 'Failed';
      last.replaceChildren(latency, `checked ${time(checks[0].checkedAt)}`);
    } else {
      last.textContent = 'Not checked yet';
    }

    row.querySelector('tbody').replaceChildren(...checks.map(check => tableRow([
      { text: dateTime(check.checkedAt) },
      { text: check.successful ? 'OK' : 'Failed', className: check.successful ? 'up' : 'down' },
      { text: check.statusCode ?? '–' },
      { text: `${check.latencyMs} ms` },
      { text: check.error ?? '', className: 'text' },
    ])));
  });
}

/** Says what went wrong, and what to do when the API wants a login. */
function problemOf(monitor, check) {
  if (!check || check.successful) return '';
  const needsLogin = check.statusCode === 401 || check.statusCode === 403;
  if (!needsLogin) return check.error;
  return check.error + (monitor.headerNames.length ? ' (check its login headers)' : ' (it may need login headers: choose Edit)');
}

function createRow() {
  const row = $('#monitor-template').content.firstElementChild.cloneNode(true);
  const button = row.querySelector('.row');
  const details = row.querySelector('.checks');
  row.querySelector('.edit').addEventListener('click', () => startEditing(row.monitor));
  row.querySelector('.pause').addEventListener('click', event => act(event.target, 'PUT',
    `/monitors/${row.monitor.id}/enabled`, { enabled: !row.monitor.enabled }));
  row.querySelector('.delete').addEventListener('click', async event => {
    if (!await confirmDelete(row.monitor.name)) return;
    if (editingId === row.monitor.id) stopEditing();
    act(event.target, 'DELETE', `/monitors/${row.monitor.id}`);
  });
  button.addEventListener('click', () => {
    details.hidden = !details.hidden;
    button.setAttribute('aria-expanded', String(!details.hidden));
  });
  $('#monitors').append(row);
  return row;
}

function renderIncidents(incidents, names) {
  $('#no-incidents').hidden = incidents.length > 0;
  $('#incidents').hidden = incidents.length === 0;
  $('#incidents tbody').replaceChildren(...incidents.map(incident => {
    const end = incident.resolvedAt ? new Date(incident.resolvedAt) : new Date();
    return tableRow([
      { text: incident.resolvedAt ? 'Resolved' : 'Open', className: incident.resolvedAt ? 'state resolved' : 'state down' },
      { text: names.get(incident.monitorId) ?? `#${incident.monitorId}`, className: 'text' },
      { text: incident.reason, className: 'text' },
      { text: dateTime(incident.startedAt) },
      { text: duration(end - new Date(incident.startedAt)) },
    ]);
  }));
}

/** Uses textContent only, so names and URLs can never be run as HTML. */
function tableRow(cells) {
  const row = document.createElement('tr');
  for (const { text, className = '' } of cells) {
    const cell = document.createElement('td');
    cell.className = className;
    cell.textContent = text;
    row.append(cell);
  }
  return row;
}

const time = iso => new Date(iso).toLocaleTimeString();
const dateTime = iso => new Date(iso).toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'medium' });

function duration(ms) {
  const seconds = Math.max(0, Math.round(ms / 1000));
  const hours = Math.floor(seconds / 3600);
  const minutes = Math.floor(seconds / 60) % 60;
  if (hours > 0) return `${hours}h ${minutes}m`;
  return minutes > 0 ? `${minutes}m ${seconds % 60}s` : `${seconds}s`;
}

/** Runs one of the row buttons and shows a failure above the list. */
async function act(button, method, path, body) {
  const notice = $('#action-error');
  button.disabled = true;
  try {
    const response = await send(method, path, body);
    notice.hidden = response.ok;
    if (!response.ok) notice.textContent = (await problemFrom(response)).detail ?? 'That did not work. Try again.';
  } catch (error) {
    console.error(error);
    notice.textContent = "Couldn't reach PulseWatch, so nothing was changed. Try again.";
    notice.hidden = false;
  } finally {
    button.disabled = false;
  }
  refreshAfterChange();
}

function confirmDelete(name) {
  const dialog = $('#delete-dialog');
  $('#delete-title').textContent = `Delete ${name}?`;
  dialog.returnValue = '';
  dialog.showModal();
  return new Promise(resolve =>
    dialog.addEventListener('close', () => resolve(dialog.returnValue === 'delete'), { once: true }));
}

async function send(method, path, body) {
  const response = await fetch(API + path, {
    method,
    headers: { 'Content-Type': 'application/json', ...csrfHeader() },
    body: body && JSON.stringify(body),
  });
  goToLoginIfNeeded(response);
  return response;
}

/** The server only sets this cookie when it has a login. */
function csrfHeader() {
  const token = document.cookie.split('; ').find(cookie => cookie.startsWith('XSRF-TOKEN='))?.split('=')[1];
  return token ? { 'X-XSRF-TOKEN': token } : {};
}

function goToLoginIfNeeded(response) {
  if (response.status === 401) location.assign('/login');
}

const problemFrom = response => response.json().catch(() => ({}));

async function refreshAfterChange() {
  await refresh();
  setTimeout(refresh, 1500); // new, edited and resumed APIs are checked within about a second
}

function startEditing(monitor) {
  resetForm();
  editingId = monitor.id;
  for (const field of ['name', 'url', 'method', 'expectedStatus', 'intervalSeconds', 'timeoutMs']) {
    form.elements[field].value = monitor[field];
  }
  monitor.headerNames.forEach(name => addHeaderRow(name));
  $('#headers').open = true;
  $('#add-heading').textContent = `Edit ${monitor.name}`;
  form.querySelector('[type=submit]').textContent = 'Save changes';
  $('#cancel-edit').hidden = false;
  form.elements.name.focus({ preventScroll: true });
  $('#add-heading').scrollIntoView({ block: 'start' });
}

function stopEditing() {
  editingId = null;
  resetForm();
  $('#headers').open = false;
  $('#add-heading').textContent = 'Watch an API';
  form.querySelector('[type=submit]').textContent = 'Start watching';
  $('#cancel-edit').hidden = true;
}

function resetForm() {
  form.reset();
  $('#header-rows').replaceChildren();
  showErrors({});
  showCurlResult(CURL_HINT);
}

function addHeaderRow(savedName = '') {
  const row = $('#header-template').content.firstElementChild.cloneNode(true);
  row.querySelector('.header-name').value = savedName;
  if (savedName) row.querySelector('.header-value').placeholder = 'Saved. Leave empty to keep it';
  row.querySelector('.remove-header').addEventListener('click', () => row.remove());
  $('#header-rows').append(row);
  return row;
}

/** An empty value is sent as null, which tells the server to keep the saved one. */
function readHeaders() {
  const headers = {};
  for (const row of $('#header-rows').children) {
    const name = row.querySelector('.header-name').value.trim();
    const value = row.querySelector('.header-value').value.trim();
    if (!name && !value) continue;
    if (!name) throw new Error('Enter a name for every header');
    if (Object.hasOwn(headers, name)) throw new Error(`The ${name} header is listed twice`);
    headers[name] = value || null;
  }
  return headers;
}

function showErrors(errors, general = '') {
  for (const slot of form.querySelectorAll('[data-error]')) {
    const message = errors[slot.dataset.error] ?? '';
    slot.textContent = message;
    form.elements[slot.dataset.error]?.setAttribute('aria-invalid', String(message !== ''));
  }
  $('#form-error').textContent = general;
  if (errors.headers) $('#headers').open = true;
  if (['expectedStatus', 'intervalSeconds', 'timeoutMs'].some(field => errors[field])) $('#options').open = true;
  form.querySelector('[aria-invalid=true]')?.focus();
}

const CURL_HINT = $('#curl-result').textContent;

function showCurlResult(message, className = '') {
  $('#curl-result').textContent = message;
  $('#curl-result').className = `hint ${className}`;
}

/** Fills in the form from a cURL command. Nothing is saved until the form is submitted. */
function importCurl(text) {
  let command;
  try {
    command = parseCurl(text);
  } catch (error) {
    showCurlResult(error.message, 'bad');
    return;
  }
  showErrors({});
  form.elements.url.value = command.url;
  form.elements.method.value = command.method;
  if (!form.elements.name.value.trim()) form.elements.name.value = suggestName(command.url);
  $('#header-rows').replaceChildren();
  for (const [name, value] of command.headers) {
    const row = addHeaderRow();
    row.querySelector('.header-name').value = name;
    row.querySelector('.header-value').value = value;
  }
  $('#headers').open = command.headers.length > 0;
  $('#curl').value = ''; // it contains the token in plain text
  const names = command.headers.map(([name]) => name);
  const found = names.length === 0 ? 'the URL. The command has no login headers'
    : `the URL and ${names.length} ${names.length === 1 ? 'header' : 'headers'} (${names.join(', ')})`;
  const button = form.querySelector('[type=submit]').textContent;
  showCurlResult([`Filled in ${found}. Check the form, then click ${button}.`, ...command.notes].join(' '), 'ok');
}

/** For example "phoenixapi-qa quotationDetails": the first part of the host and the last readable part of the path. */
function suggestName(address) {
  const url = new URL(address);
  const host = /^[\d.]+$|^\[/.test(url.hostname) ? url.hostname : url.hostname.replace(/^www\./, '').split('.')[0];
  const part = url.pathname.split('/').filter(segment => /^[a-z][a-z_-]*$/i.test(segment)).pop();
  return (part ? `${host} ${part}` : host).slice(0, 100);
}

$('#curl').addEventListener('paste', () => setTimeout(() => importCurl($('#curl').value)));
$('#curl').addEventListener('change', event => { if (event.target.value.trim()) importCurl(event.target.value); });

// People also paste the whole command into the URL field.
form.elements.url.addEventListener('paste', event => {
  const text = event.clipboardData.getData('text');
  if (!/^\s*curl(\.exe)?\s/i.test(text)) return;
  event.preventDefault();
  importCurl(text);
});

$('#add-header').addEventListener('click', () => addHeaderRow().querySelector('.header-name').focus());
$('#cancel-edit').addEventListener('click', stopEditing);

form.addEventListener('submit', async event => {
  event.preventDefault();
  // Empty fields are left out, so the server applies its defaults or reports what is missing.
  const body = Object.fromEntries([...new FormData(form)]
    .map(([field, value]) => [field, value.trim()])
    .filter(([, value]) => value !== ''));
  try {
    body.headers = readHeaders();
  } catch (error) {
    showErrors({ headers: error.message });
    return;
  }
  const button = form.querySelector('[type=submit]');
  button.disabled = true;
  try {
    const response = editingId === null
      ? await send('POST', '/monitors', body)
      : await send('PUT', `/monitors/${editingId}`, body);
    if (response.ok) {
      stopEditing();
      refreshAfterChange();
    } else {
      const problem = await problemFrom(response);
      showErrors(problem.errors ?? {}, problem.errors ? '' : problem.detail ?? 'Could not save this API.');
    }
  } catch (error) {
    console.error(error);
    showErrors({}, "Couldn't reach PulseWatch, so nothing was saved. Try again.");
  } finally {
    button.disabled = false;
  }
});

$('#logout').hidden = !csrfHeader()['X-XSRF-TOKEN'];
$('#logout').addEventListener('click', async () => {
  await fetch('/logout', { method: 'POST', headers: csrfHeader() });
  location.assign('/login?logout');
});

(async function loop() {
  await refresh();
  setTimeout(loop, REFRESH_MS);
})();
