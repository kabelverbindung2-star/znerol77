import { spawn } from 'child_process'

/**
 * Drückt im offiziellen Minecraft-Launcher selbst auf "Spielen" (nur Windows).
 * Sucht bis zu 60 Sekunden lang im Fenster "Minecraft Launcher" einen Knopf namens
 * Spielen/Play (über die Windows-Bedienhilfe "UI Automation") und löst ihn aus.
 * Gibt true zurück, wenn der Knopf gefunden und gedrückt wurde.
 */
export const SKRIPT = `
Add-Type -AssemblyName UIAutomationClient, UIAutomationTypes
$A = [System.Windows.Automation.AutomationElement]
$namen = @('play', 'spielen', 'jouer', 'jugar')
$knopf = New-Object System.Windows.Automation.PropertyCondition($A::ControlTypeProperty, [System.Windows.Automation.ControlType]::Button)
$ende = (Get-Date).AddSeconds(60)
while ((Get-Date) -lt $ende) {
  $fenster = Get-Process | Where-Object { $_.MainWindowHandle -ne 0 -and $_.MainWindowTitle -like '*Minecraft*Launcher*' }
  foreach ($p in $fenster) {
    try {
      $wurzel = $A::FromHandle($p.MainWindowHandle)
      foreach ($b in $wurzel.FindAll([System.Windows.Automation.TreeScope]::Descendants, $knopf)) {
        $name = ($b.Current.Name).Trim().ToLower()
        if ($namen -contains $name -and $b.Current.IsEnabled) {
          Start-Sleep -Milliseconds 800
          $b.GetCurrentPattern([System.Windows.Automation.InvokePattern]::Pattern).Invoke()
          exit 0
        }
      }
    } catch { }
  }
  Start-Sleep -Milliseconds 1000
}
exit 1
`

export function spielenDruecken(): Promise<boolean> {
  if (process.platform !== 'win32') {
    return Promise.resolve(false)
  }
  const kodiert = Buffer.from(SKRIPT, 'utf16le').toString('base64')
  return new Promise((fertig) => {
    const ps = spawn('powershell.exe', ['-NoProfile', '-NonInteractive', '-ExecutionPolicy', 'Bypass', '-EncodedCommand', kodiert], {
      windowsHide: true,
      stdio: 'ignore'
    })
    ps.on('error', () => fertig(false))
    ps.on('exit', (code) => fertig(code === 0))
  })
}
