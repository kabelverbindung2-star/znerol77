// Nach dem Packen auf einem Mac: „ad hoc“ signieren (ohne Entwicklerkonto). Auf Linux gepackt bleibt die Intel-App ganz
// unsigniert, das nehmen Intel-Macs an (nur Programme für Apple-Chips müssen signiert sein).
const { execFileSync } = require('child_process')
const { join } = require('path')

exports.default = async (k) => {
  if (k.electronPlatformName !== 'darwin' || process.platform !== 'darwin') {
    return
  }
  const app = join(k.appOutDir, `${k.packager.appInfo.productFilename}.app`)
  execFileSync('/usr/bin/codesign', ['--force', '--deep', '--sign', '-', app], { stdio: 'inherit' })
  execFileSync('/usr/bin/codesign', ['--verify', '--deep', '--strict', app], { stdio: 'inherit' })
}
