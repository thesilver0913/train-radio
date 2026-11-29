// エラーログ・クラッシュレポート(PC版クライアント・サーバー管理アプリで共通。各 main.rs から #[path] で読み込む)
use std::io::Write;
use std::path::{Path, PathBuf};

/// Rust側が異常終了(panic)したら、内容とバックトレースを <dir>/<name>-crash.log に追記する
pub fn install_panic_hook(dir: PathBuf, name: &'static str) {
    let prev = std::panic::take_hook();
    std::panic::set_hook(Box::new(move |info| {
        let _ = std::fs::create_dir_all(&dir);
        let text = format!("{} [CRASH] {name}: {info}\n{}\n", now(), std::backtrace::Backtrace::force_capture());
        if let Ok(mut f) = std::fs::OpenOptions::new().create(true).append(true).open(dir.join(format!("{name}-crash.log"))) {
            let _ = f.write_all(text.as_bytes());
        }
        prev(info);
    }));
}

/// ログを <dir>/<file> に保存してエクスプローラーで表示する。同じフォルダの <crash>-crash.log があれば末尾に付ける
pub fn save_log(dir: &Path, file: &str, text: &str, crash: &str) -> Result<String, String> {
    if file.is_empty() || !file.chars().all(|c| c.is_ascii_alphanumeric() || "-_.".contains(c)) || !file.ends_with(".txt") {
        return Err("ファイル名が不正です".into());
    }
    std::fs::create_dir_all(dir).map_err(|e| format!("フォルダを作れません: {e}"))?;
    let mut out = text.to_string();
    if let Ok(c) = std::fs::read_to_string(dir.join(format!("{crash}-crash.log"))) {
        out.push_str("\n\n--- アプリの異常終了 ---\n");
        out.push_str(&c);
    }
    let path = dir.join(file);
    std::fs::write(&path, out).map_err(|e| format!("保存できません: {e}"))?;
    reveal(&path);
    Ok(path.display().to_string())
}

/// エクスプローラーでファイルを選択した状態で開く
pub fn reveal(path: &Path) {
    let mut c = std::process::Command::new("explorer.exe");
    #[cfg(windows)]
    {
        use std::os::windows::process::CommandExt;
        c.raw_arg(format!("/select,\"{}\"", path.display()));
    }
    let _ = c.spawn();
}

/// 現在時刻(UTC) "YYYY-MM-DD HH:MM:SS UTC"。時刻ライブラリを増やさないため自前で計算する
fn now() -> String {
    let s = std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map(|d| d.as_secs() as i64).unwrap_or(0);
    let (days, rem) = (s.div_euclid(86_400), s.rem_euclid(86_400));
    // days → 年月日(Howard Hinnant の civil_from_days)
    let z = days + 719_468;
    let era = z.div_euclid(146_097);
    let doe = z - era * 146_097;
    let yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365;
    let doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
    let mp = (5 * doy + 2) / 153;
    let d = doy - (153 * mp + 2) / 5 + 1;
    let m = if mp < 10 { mp + 3 } else { mp - 9 };
    let y = yoe + era * 400 + if m <= 2 { 1 } else { 0 };
    format!("{y:04}-{m:02}-{d:02} {:02}:{:02}:{:02} UTC", rem / 3600, rem % 3600 / 60, rem % 60)
}
