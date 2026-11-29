// エラーログ・クラッシュレポート(PC版・Android版で共通)
//  画面のエラー、console.error/warn、接続の出来事を端末内(localStorage)に直近400行まで記録し、
//  設定やログイン画面の「ログを書き出す」でファイル保存(PC版) / 共有メニュー(Android版) / ダウンロード(ブラウザ)する
(() => {
  const K = 'trainradio.log', MAX = 400;
  let lines = []; try { lines = JSON.parse(localStorage.getItem(K)) || []; } catch (e) {}
  let timer = null;
  const flush = () => { clearTimeout(timer); timer = null; try { localStorage.setItem(K, JSON.stringify(lines)); } catch (e) {} };
  const str = (x) => {
    if (x instanceof Error) return x.stack || x.message;
    if (x && typeof x === 'object') { try { return JSON.stringify(x); } catch (e) { return String(x); } }
    return String(x);
  };
  function add(level, ...a) {
    lines.push(`${new Date().toISOString()} [${level}] ${a.map(str).join(' ').slice(0, 4000)}`);
    if (lines.length > MAX) lines.splice(0, lines.length - MAX);
    if (level === 'CRASH' || level === 'ERROR') flush(); else if (!timer) timer = setTimeout(flush, 2000);
  }
  for (const lv of ['error', 'warn']) { const o = console[lv].bind(console); console[lv] = (...a) => { add(lv.toUpperCase(), ...a); o(...a); }; }
  addEventListener('error', (e) => add('CRASH', e.error ? str(e.error) : `${e.message} (${e.filename}:${e.lineno}:${e.colno})`));
  addEventListener('unhandledrejection', (e) => add('CRASH', 'Promise:', e.reason));
  addEventListener('pagehide', flush);

  const stamp = () => { const d = new Date(), p = (n) => String(n).padStart(2, '0'); return `${d.getFullYear()}${p(d.getMonth() + 1)}${p(d.getDate())}-${p(d.getHours())}${p(d.getMinutes())}${p(d.getSeconds())}`; };
  // header: 書き出し時に先頭へ付ける情報(バージョン・設定など)
  async function exportLog(header) {
    flush();
    const A = window.TrainRadioApp, T = window.__TAURI__;
    const crash = A && A.crashLog ? A.crashLog() : '';
    const text = [header, '', '--- ログ ---', ...lines, ...(crash ? ['', '--- アプリの異常終了 ---', crash] : [])].join('\n');
    if (T) return { saved: await T.core.invoke('save_log', { file: `trainradio-log-${stamp()}.txt`, text }) };   // ドキュメント\TrainRadio\logs に保存してフォルダを開く
    if (A && A.shareLog) { A.shareLog(text); return { shared: true }; }
    const a = document.createElement('a'); a.href = URL.createObjectURL(new Blob([text], { type: 'text/plain' }));
    a.download = `trainradio-log-${stamp()}.txt`; a.click(); setTimeout(() => URL.revokeObjectURL(a.href), 1000);
    return { downloaded: true };
  }
  window.AppLog = { info: (...a) => add('INFO', ...a), warn: (...a) => add('WARN', ...a), error: (...a) => add('ERROR', ...a), export: exportLog };
})();
