const { loadApp, requireApp, FIXTURES } = require('./setup/loadApp');

const { formatRate, formatMoney, barWidths, applyPreset, daysUntil, createApi, initApp } = requireApp();

describe('helper edge cases', () => {
  test('formatRate treats NaN as n/a', () => {
    expect(formatRate(NaN)).toBe('n/a');
  });

  test('formatRate rounds to one decimal place', () => {
    expect(formatRate(0.12345)).toBe('12.3%');
  });

  test('formatRate rounds 0.9995 up to 100.0%', () => {
    expect(formatRate(0.9995)).toBe('100.0%');
  });

  test('formatMoney shows a negative sign before the pound sign', () => {
    expect(formatMoney(-1234.5)).toBe('-£1,234.50');
  });

  test('formatMoney groups millions with separators', () => {
    expect(formatMoney(1234567.891)).toBe('£1,234,567.89');
  });

  test('formatMoney adds a separator at exactly one thousand', () => {
    expect(formatMoney(1000)).toBe('£1,000.00');
  });

  test('formatMoney accepts a numeric string', () => {
    expect(formatMoney('42.1')).toBe('£42.10');
  });

  test('formatMoney has no separator below one thousand', () => {
    expect(formatMoney(999.99)).toBe('£999.99');
  });

  test('barWidths gives zeros when every value is zero', () => {
    expect(barWidths([0, 0], 200)).toEqual([0, 0]);
  });

  test('barWidths gives zeros when the explicit maximum is zero', () => {
    expect(barWidths([5, 10], 200, 0)).toEqual([0, 0]);
  });

  test('barWidths clamps negative values to zero', () => {
    expect(barWidths([-5, 10], 100)).toEqual([0, 100]);
  });

  test('barWidths treats null values as zero', () => {
    expect(barWidths([null, 4], 100)).toEqual([0, 100]);
  });

  test('barWidths rounds to two decimal places', () => {
    expect(barWidths([1, 3], 100)).toEqual([33.33, 100]);
  });

  test('applyPreset with one day starts yesterday', () => {
    expect(applyPreset(1, '2026-09-21')).toEqual({ from: '2026-09-20', to: '2026-09-21' });
  });

  test('applyPreset with zero days gives a single-day range', () => {
    expect(applyPreset(0, '2026-09-21')).toEqual({ from: '2026-09-21', to: '2026-09-21' });
  });

  test('applyPreset crosses a year boundary', () => {
    expect(applyPreset(7, '2026-01-03')).toEqual({ from: '2025-12-27', to: '2026-01-03' });
  });

  test('applyPreset counts 29 February in a leap year', () => {
    expect(applyPreset(1, '2028-03-01')).toEqual({ from: '2028-02-29', to: '2028-03-01' });
  });

  test('daysUntil counts across a month end', () => {
    expect(daysUntil('2026-10-15', '2026-09-21')).toBe(24);
  });

  test('daysUntil counts across a year end', () => {
    expect(daysUntil('2027-01-01', '2026-12-31')).toBe(1);
  });

  test('daysUntil is negative for a date that has passed', () => {
    expect(daysUntil('2026-09-01', '2026-09-21')).toBe(-20);
  });

  test('daysUntil counts the leap day', () => {
    expect(daysUntil('2028-03-01', '2028-02-28')).toBe(2);
  });

  test('exports the public helpers as functions', () => {
    [initApp, createApi, formatRate, formatMoney, barWidths, applyPreset, daysUntil].forEach((fn) => {
      expect(typeof fn).toBe('function');
    });
  });
});

describe('render edge cases', () => {
  test('a null on-time rate is labelled n/a', async () => {
    const { document } = await loadApp({
      onTime: [{ carrier: 'New Carrier', delivered: 0, onTime: 0, rate: null }]
    });
    const values = Array.from(document.querySelectorAll('#chart-on-time .bar-value')).map((t) => t.textContent);
    expect(values).toEqual(['n/a']);
  });

  test('a null on-time rate draws a zero-width bar without the warn class', async () => {
    const { document } = await loadApp({
      onTime: [{ carrier: 'New Carrier', delivered: 0, onTime: 0, rate: null }]
    });
    const bar = document.querySelector('#chart-on-time rect.bar');
    expect(bar.getAttribute('width')).toBe('0');
    expect(bar.classList.contains('warn')).toBe(false);
  });

  test('a rate of exactly 95% is not flagged', async () => {
    const { document } = await loadApp({
      onTime: [{ carrier: 'Edge Case', delivered: 20, onTime: 19, rate: 0.95 }]
    });
    expect(document.querySelector('#chart-on-time rect.bar').classList.contains('warn')).toBe(false);
  });

  test('a rate just under 95% is flagged', async () => {
    const { document } = await loadApp({
      onTime: [{ carrier: 'Edge Case', delivered: 1000, onTime: 949, rate: 0.9499 }]
    });
    expect(document.querySelector('#chart-on-time rect.bar').classList.contains('warn')).toBe(true);
  });

  test('a contract that has already ended says how long ago', async () => {
    const { document } = await loadApp({
      vendors: [{
        id: 9, name: 'Old Supplier', category: 'Packaging', annualSpend: 1000,
        contractEnd: '2026-09-01', noticeDays: 30, owner: 'Dana Ng',
        daysUntilContractEnd: -20, inNoticeWindow: false
      }]
    });
    const end = document.querySelector('#vendors-list [data-vendor="Old Supplier"] .vendor-end');
    expect(end.textContent).toBe('Ends 2026-09-01 (ended 20 days ago), 30 days notice');
  });

  test('a vendor whose contract has already ended is highlighted for renewal', async () => {
    const { document } = await loadApp({
      vendors: [{
        id: 9, name: 'Old Supplier', category: 'Packaging', annualSpend: 1000,
        contractEnd: '2026-09-01', noticeDays: 30, owner: 'Dana Ng',
        daysUntilContractEnd: -20, inNoticeWindow: false
      }]
    });
    const li = document.querySelector('#vendors-list [data-vendor="Old Supplier"]');
    expect(li.classList.contains('renewal-due')).toBe(true);
  });

  test('the vendor meta line shows category, formatted spend and owner', async () => {
    const { document } = await loadApp({
      vendors: [{
        id: 9, name: 'Old Supplier', category: 'Packaging', annualSpend: 1000,
        contractEnd: '2026-12-31', noticeDays: 30, owner: 'Dana Ng',
        daysUntilContractEnd: 101, inNoticeWindow: false
      }]
    });
    const meta = document.querySelector('#vendors-list [data-vendor="Old Supplier"] .vendor-meta');
    expect(meta.textContent).toBe('Packaging · £1,000.00 a year · Dana Ng');
  });

  test('an empty on-time list draws no bars', async () => {
    const { document } = await loadApp({ onTime: [] });
    expect(document.querySelectorAll('#chart-on-time .bar-row')).toHaveLength(0);
  });

  test('an empty ticket list draws no columns', async () => {
    const { document } = await loadApp({ ticketsByCategory: [] });
    expect(document.querySelectorAll('#chart-tickets .bar-col')).toHaveLength(0);
  });

  test('the ticket column label shows open and total counts', async () => {
    const { document } = await loadApp();
    const first = document.querySelector('#chart-tickets .bar-value');
    expect(first.textContent).toBe('41 open / 90');
  });

  test('the first late delivery row shows every field in order', async () => {
    const { document } = await loadApp();
    const cells = Array.from(document.querySelectorAll('#late-body tr[data-order="MF-01801"] td'))
      .map((td) => td.textContent);
    expect(cells).toEqual(['MF-01801', 'Kessler Logistics', '2026-09-12', '2026-09-17', '5']);
  });

  test('the days-late cell is right-aligned with the num class', async () => {
    const { document } = await loadApp();
    const cell = document.querySelector('#late-body tr[data-order="MF-01801"] td:last-child');
    expect(cell.classList.contains('num')).toBe(true);
  });

  test('a category with no tickets gets a zero-height column', async () => {
    const { document } = await loadApp({
      ticketsByCategory: [{ category: 'None', open: 0, total: 0 }]
    });
    expect(document.querySelector('#chart-tickets rect.bar').getAttribute('height')).toBe('0');
  });

  test('the open tickets tile shows zero when there are none', async () => {
    const { document } = await loadApp({
      kpis: Object.assign({}, FIXTURES.kpis, { openTickets: 0 })
    });
    expect(document.querySelector('#kpi-open-tickets .kpi-value').textContent).toBe('0');
  });

  test('the status line shows the dashboard error before the vendors error', async () => {
    const { document } = await loadApp({ failing: ['/api/vendors', '/api/kpis'] });
    expect(document.getElementById('status-line').textContent)
      .toMatch(/^Could not load the dashboard:/);
  });

  test('the late table shows at most 20 rows even when more exist', async () => {
    const many = Array.from({ length: 25 }, (_, i) => ({
      orderRef: 'MF-' + (i + 1),
      carrier: 'Kessler Logistics',
      promisedDate: '2026-09-01',
      deliveredDate: '2026-09-05',
      daysLate: 4
    }));
    const { document } = await loadApp({ late: many });
    expect(document.querySelectorAll('#late-body tr')).toHaveLength(20);
  });

  test('an empty vendor list shows no vendor items', async () => {
    const { document } = await loadApp({ vendors: [] });
    expect(document.querySelectorAll('#vendors-list .vendor')).toHaveLength(0);
  });

  test('a zero revenue total is shown as £0.00', async () => {
    const { document } = await loadApp({
      kpis: Object.assign({}, FIXTURES.kpis, { revenue: 0 })
    });
    expect(document.querySelector('#kpi-revenue .kpi-value').textContent).toBe('£0.00');
  });

  test('the 30-day preset is marked active on first load', async () => {
    const { document } = await loadApp();
    expect(document.getElementById('preset-30').classList.contains('active')).toBe(true);
    expect(document.getElementById('preset-7').classList.contains('active')).toBe(false);
  });
});

describe('API client edge cases', () => {
  function okFetch(seen, body) {
    return function (url) {
      seen.push(url);
      return Promise.resolve({ ok: true, status: 200, json: () => Promise.resolve(body) });
    };
  }

  test('health returns the parsed JSON body', async () => {
    const api = createApi(okFetch([], { status: 'UP', today: '2026-09-21' }));
    await expect(api.health()).resolves.toEqual({ status: 'UP', today: '2026-09-21' });
  });

  test('a non-OK response rejects with the status and URL', async () => {
    const api = createApi(() => Promise.resolve({ ok: false, status: 404, json: () => Promise.resolve({}) }));
    await expect(api.vendors()).rejects.toThrow('Request failed: 404 /api/vendors');
  });

  test('kpis puts the from and to dates into the query string', async () => {
    const seen = [];
    const api = createApi(okFetch(seen, {}));
    await api.kpis('2026-01-01', '2026-01-31');
    expect(seen[0]).toBe('/api/kpis?from=2026-01-01&to=2026-01-31');
  });

  test('onTime calls the carrier endpoint with the range', async () => {
    const seen = [];
    const api = createApi(okFetch(seen, []));
    await api.onTime('2026-01-01', '2026-01-31');
    expect(seen[0]).toBe('/api/deliveries/on-time?from=2026-01-01&to=2026-01-31');
  });

  test('late passes the limit after the range', async () => {
    const seen = [];
    const api = createApi(okFetch(seen, []));
    await api.late('2026-01-01', '2026-01-31', 5);
    expect(seen[0]).toBe('/api/deliveries/late?from=2026-01-01&to=2026-01-31&limit=5');
  });

  test('ticketsByCategory calls the tickets endpoint with the range', async () => {
    const seen = [];
    const api = createApi(okFetch(seen, []));
    await api.ticketsByCategory('2026-01-01', '2026-01-31');
    expect(seen[0]).toBe('/api/tickets/by-category?from=2026-01-01&to=2026-01-31');
  });

  test('vendors is called without any query string', async () => {
    const seen = [];
    const api = createApi(okFetch(seen, []));
    await api.vendors();
    expect(seen[0]).toBe('/api/vendors');
  });
});
