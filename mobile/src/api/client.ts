import AsyncStorage from '@react-native-async-storage/async-storage'
import axios from 'axios'
import { Platform } from 'react-native'

export const TOKEN_STORAGE_KEY = 'serp.token'

// Android emulator'de host makineye 10.0.2.2 uzerinden erisilir; iOS
// simulator/web'de localhost yeterlidir. Gercek cihazda SERP_API_BASE_URL
// ortam degiskeni (app.json -> extra) ile gecersiz kilinabilir.
const DEFAULT_BASE_URL = Platform.OS === 'android' ? 'http://10.0.2.2:8080' : 'http://localhost:8080'

export const apiClient = axios.create({
  baseURL: DEFAULT_BASE_URL,
})

apiClient.interceptors.request.use(async (config) => {
  const token = await AsyncStorage.getItem(TOKEN_STORAGE_KEY)
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})
