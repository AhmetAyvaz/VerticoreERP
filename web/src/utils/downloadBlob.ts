import { apiClient } from '../api/client'

/**
 * bkz. PROGRESS madde 120 - backend'in `ResponseEntity<byte[]>` (xlsx + Content-Disposition)
 * döndürdüğü uçları indirir. `Content-Disposition` başlığındaki dosya adını kullanır, yoksa
 * `fallbackName`. (bkz. `ChartOfAccountsPage.onDownloadTemplate` deseni.)
 */
export async function downloadFromApi(url: string, fallbackName: string, params?: Record<string, unknown>) {
  const res = await apiClient.get(url, { responseType: 'blob', params })
  const cd = (res.headers?.['content-disposition'] as string | undefined) ?? ''
  let name = fallbackName
  const star = /filename\*=UTF-8''([^;]+)/i.exec(cd)
  const plain = /filename="?([^";]+)"?/i.exec(cd)
  if (star) name = decodeURIComponent(star[1].trim())
  else if (plain) name = plain[1].trim()
  const objectUrl = window.URL.createObjectURL(new Blob([res.data]))
  const a = document.createElement('a')
  a.href = objectUrl
  a.download = name
  document.body.appendChild(a)
  a.click()
  a.remove()
  window.URL.revokeObjectURL(objectUrl)
}
