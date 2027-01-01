//! Offline system speech synthesis across Linux, macOS, and Windows.

use std::path::PathBuf;
use std::process::{Child, Command, Stdio};

/// State of the desktop read-aloud engine.
#[derive(Debug, Default)]
pub struct SpeechEngine {
    child: Option<Child>,
    text_file: Option<PathBuf>,
    pub available: Option<String>,
    pub speaking: bool,
}

impl SpeechEngine {
    /// Detects an installed offline speech synthesizer.
    pub fn detect() -> Self {
        Self {
            child: None,
            text_file: None,
            available: available_backend(),
            speaking: false,
        }
    }

    /// Speaks text using the platform synthesizer; returns a user-facing status message.
    pub fn speak(&mut self, text: &str, rate: f32) -> Result<(), String> {
        self.stop();
        let text = text.trim();
        if text.is_empty() {
            return Err("No text to read aloud.".to_owned());
        }
        let backend = self.available.clone().ok_or_else(|| {
            "No offline speech engine found. Install espeak-ng (Linux) or enable system voice (macOS/Windows).".to_owned()
        })?;

        // Pass chapter text via a temporary UTF-8 file: avoids ARG_MAX limits on long
        // chapters and eliminates shell/command-line escaping risks.
        let path = std::env::temp_dir().join(format!("readerex-tts-{}.txt", std::process::id()));
        std::fs::write(&path, text).map_err(|e| format!("Cannot stage speech text: {e}"))?;
        let wpm = ((145.0 * rate.clamp(0.5, 2.5)) as i32).to_string();

        let result = match backend.as_str() {
            "espeak-ng" | "espeak" => Command::new(&backend)
                .args(["-s", &wpm, "-f"])
                .arg(&path)
                .stdout(Stdio::null())
                .stderr(Stdio::null())
                .spawn(),
            "say" => Command::new("say")
                .args(["-r", &wpm, "-f"])
                .arg(&path)
                .stdout(Stdio::null())
                .stderr(Stdio::null())
                .spawn(),
            _ => {
                // Windows SAPI via PowerShell; path is single-quote escaped.
                let escaped = path.display().to_string().replace('\'', "''");
                let ps = format!(
                    "$t = Get-Content -Raw -Encoding UTF8 '{escaped}'; $s = New-Object -ComObject SAPI.SpVoice; $s.Rate = {}; $s.Speak($t)",
                    (((rate.clamp(0.5, 2.0) - 1.0) * 5.0) as i32)
                );
                Command::new("powershell")
                    .args(["-NoProfile", "-NonInteractive", "-Command", &ps])
                    .stdout(Stdio::null())
                    .stderr(Stdio::null())
                    .spawn()
            }
        };
        match result {
            Ok(child) => {
                self.child = Some(child);
                self.text_file = Some(path);
                self.speaking = true;
                Ok(())
            }
            Err(e) => {
                let _ = std::fs::remove_file(&path);
                Err(format!("Cannot start speech engine: {e}"))
            }
        }
    }

    /// Stops any active speech and removes its staged text file.
    pub fn stop(&mut self) {
        if let Some(mut child) = self.child.take() {
            let _ = child.kill();
            let _ = child.wait();
        }
        self.cleanup_file();
        self.speaking = false;
    }

    /// Cleans up finished processes.
    pub fn poll(&mut self) {
        if let Some(child) = &mut self.child {
            if let Ok(Some(_)) = child.try_wait() {
                self.child = None;
                self.cleanup_file();
                self.speaking = false;
            }
        }
    }

    fn cleanup_file(&mut self) {
        if let Some(path) = self.text_file.take() {
            let _ = std::fs::remove_file(path);
        }
    }
}

impl Drop for SpeechEngine {
    fn drop(&mut self) {
        self.stop();
    }
}

fn available_backend() -> Option<String> {
    #[cfg(target_os = "macos")]
    {
        return Some("say".to_owned());
    }
    #[cfg(target_os = "windows")]
    {
        return Some("powershell".to_owned());
    }
    #[cfg(not(any(target_os = "macos", target_os = "windows")))]
    {
        for name in ["espeak-ng", "espeak"] {
            if Command::new(name)
                .arg("--version")
                .stdout(Stdio::null())
                .stderr(Stdio::null())
                .status()
                .is_ok_and(|s| s.success())
            {
                return Some(name.to_owned());
            }
        }
        None
    }
}
