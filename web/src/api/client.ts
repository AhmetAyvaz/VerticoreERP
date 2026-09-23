import axios from 'axios'

export const TOKEN_STORAGE_KEY = 'serp.token'
const REMEMBERED_USERNAME_KEY = 'serp.rememberedUsername'

/**
 * bkz. "MASTER PROMPT: KULLANICI YÖNETİMİ MODÜLÜ VE LOGİN EKRANI YENİLEMESİ" bölüm 2 - "Beni
 * Hatırla" checkbox'ı. İşaretliyse oturum KALICI depoda (`localStorage` - tarayıcı tamamen
 * kapatılıp yeniden açılsa DAHİ hayatta kalır) tutulur; işaretli DEĞİLSE sekme-ömürlü depoda
 * (`sessionStorage` - sekme/tarayıcı kapanınca OTOMATİK silinir) tutulur. Bu yardımcılar önceki
 * "her zaman localStorage" davranışının yerine geçer (tek çağrı noktası - `AuthContext.tsx`).
 * ŞİFRENİN KENDİSİ hiçbir zaman saklanmaz - yalnızca JWT ve (varsa) hatırlanan kullanıcı adı.
 */
export function readToken(): string | null {
  return localStorage.getItem(TOKEN_STORAGE_KEY) ?? sessionStorage.getItem(TOKEN_STORAGE_KEY)
}

export function writeToken(token: string, remember: boolean) {
  if (remember) {
    localStorage.setItem(TOKEN_STORAGE_KEY, token)
    sessionStorage.removeItem(TOKEN_STORAGE_KEY)
  } else {
    sessionStorage.setItem(TOKEN_STORAGE_KEY, token)
    localStorage.removeItem(TOKEN_STORAGE_KEY)
  }
}

export function clearToken() {
  localStorage.removeItem(TOKEN_STORAGE_KEY)
  sessionStorage.removeItem(TOKEN_STORAGE_KEY)
}

export function readSessionField(key: string): string | null {
  return localStorage.getItem(key) ?? sessionStorage.getItem(key)
}

export function writeSessionField(key: string, value: string, remember: boolean) {
  if (remember) {
    localStorage.setItem(key, value)
    sessionStorage.removeItem(key)
  } else {
    sessionStorage.setItem(key, value)
    localStorage.removeItem(key)
  }
}

export function clearSessionField(key: string) {
  localStorage.removeItem(key)
  sessionStorage.removeItem(key)
}

/** Yalnızca giriş formundaki "Kullanıcı adı" alanını bir sonraki ziyarette önceden doldurmak
 * için - oturumun kendisinden BAĞIMSIZ, her zaman `localStorage`da (oturum süresiyle sınırlı
 * değil, kullanıcı checkbox'ı işaretli bıraktığı sürece kalıcı). */
export function getRememberedUsername(): string {
  return localStorage.getItem(REMEMBERED_USERNAME_KEY) ?? ''
}

export function setRememberedUsername(username: string, remember: boolean) {
  if (remember && username.trim()) {
    localStorage.setItem(REMEMBERED_USERNAME_KEY, username.trim())
  } else {
    localStorage.removeItem(REMEMBERED_USERNAME_KEY)
  }
}

export const apiClient = axios.create({
  baseURL: '/',
})

apiClient.interceptors.request.use((config) => {
  const token = readToken()
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

/**
 * bkz. PROGRESS madde 115 QA bulgusu (FINDING-8) - yetki hatası (403) dönen bir istek
 * sessizce yutulup sayfa "0 kayıt" gösteriyordu. Interceptor artık global bir olay
 * yayınlar; `NotificationProvider` bunu dinleyip kullanıcıya bir uyarı toast'ı gösterir
 * (apiClient React ağacının DIŞINDA olduğu için doğrudan `useNotification` çağıramaz).
 */
export const API_FORBIDDEN_EVENT = 'serp:api-forbidden'

apiClient.interceptors.response.use(
  (response) => response,
  (error) => {
    const status = error.response?.status
    // /api/auth/** (davet kabul, şifre sıfırlama, giriş) 401'i "oturum düştü" değil formun kendi hatasıdır
    // ("Davet bağlantısı geçersiz veya süresi dolmuş" vb.) - login'e atılırsa kullanıcı mesajı hiç göremez.
    const isAuthEndpoint = String(error.config?.url ?? '').startsWith('/api/auth/')
    if (status === 401 && !isAuthEndpoint) {
      clearToken()
      if (window.location.pathname !== '/login') {
        window.location.href = '/login'
      }
    } else if (status === 403) {
      // Okuma (arka planda yüklenen veri) için genel mesaj; bir İŞLEM (kaydet/onayla/sil...) reddedildiğinde
      // backend'in ekran + gerekli izin mesajı gösterilir (madde 242 adım 4 - "Bu işlem için yetkiniz yok (Giden
      // Faturalar). Gerekli izin: SALES.INVOICES.CREATE") - yönetici hangi izni vermesi gerektiğini görür.
      const method = String(error.config?.method ?? 'get').toLowerCase()
      const backendMessage = error.response?.data?.message
      window.dispatchEvent(
        new CustomEvent(API_FORBIDDEN_EVENT, {
          detail:
            method !== 'get' && typeof backendMessage === 'string' && backendMessage
              ? backendMessage
              : 'Bu sayfadaki bazı bilgilere erişim yetkiniz yok. Lütfen sistem yöneticinizle görüşün.',
        }),
      )
    }
    return Promise.reject(error)
  },
)
