import { join } from 'path'

/** Alle Ordner des Launchers. Alles liegt in einem eigenen Ordner, das normale .minecraft bleibt unberührt. */
export interface Pfade {
  basis: string
  versionen: string
  bibliotheken: string
  assets: string
  runtime: string
  /** Spielordner: mods, config, saves, Screenshots usw. */
  instanz: string
  natives: string
}

export function pfadeVon(basis: string): Pfade {
  return {
    basis,
    versionen: join(basis, 'versions'),
    bibliotheken: join(basis, 'libraries'),
    assets: join(basis, 'assets'),
    runtime: join(basis, 'runtime'),
    instanz: join(basis, 'instanz'),
    natives: join(basis, 'natives')
  }
}

/** Pfad einer Maven-Bibliothek aus "gruppe:name:version[:klassifikator]". */
export function mavenPfad(koordinate: string): string {
  const [ohneEndung, endung = 'jar'] = koordinate.split('@')
  const [gruppe, name, version, klassifikator] = ohneEndung.split(':')
  const datei = `${name}-${version}${klassifikator ? `-${klassifikator}` : ''}.${endung}`
  return [...gruppe.split('.'), name, version, datei].join('/')
}
