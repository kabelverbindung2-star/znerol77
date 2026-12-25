// Nach dem Packen für den Mac: „ad hoc“ signieren (ohne Entwicklerkonto). Ohne das hält macOS die geänderte App für kaputt.
const { execFileSync } = require('child_process')
const { join } = require('path')

exports.default = async (k) => {
  if (k.electronPlatformName !== 'darwin') {
    return
  }
  const app = join(k.appOutDir, `${k.packager.appInfo.productFilename}.app`)
  execFileSync('/usr/bin/codesign', ['--force', '--deep', '--sign', '-', app], { stdio: 'inherit' })
  execFileSync('/usr/bin/codesign', ['--verify', '--deep', '--strict', app], { stdio: 'inherit' })
}
