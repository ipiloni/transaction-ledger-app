/**
 * Hands a file the app already holds (a Blob) to the browser's own download: a temporary object URL on
 * a link with `download`, clicked and released. Nothing is opened in a new tab and no page is left.
 */
export function saveFile(blob: Blob, fileName: string): void {
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = fileName
  link.rel = 'noopener'
  document.body.append(link)
  link.click()
  link.remove()
  // Revoked on the next tick: the browser has taken the file by then.
  setTimeout(() => URL.revokeObjectURL(url), 0)
}
