import AsyncStorage from '@react-native-async-storage/async-storage'
import { createContext, useContext, useEffect, useMemo, useState, type ReactNode } from 'react'
import { apiClient, TOKEN_STORAGE_KEY } from '../api/client'
import type { LoginResponse } from '../api/types'

interface AuthState {
  token: string | null
  username: string | null
  loading: boolean
  login: (username: string, password: string) => Promise<void>
  logout: () => Promise<void>
}

const AuthContext = createContext<AuthState | undefined>(undefined)

export function AuthProvider({ children }: { children: ReactNode }) {
  const [token, setToken] = useState<string | null>(null)
  const [username, setUsername] = useState<string | null>(null)
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    AsyncStorage.getItem(TOKEN_STORAGE_KEY).then((stored) => {
      setToken(stored)
      setLoading(false)
    })
  }, [])

  const login = async (loginUsername: string, password: string) => {
    const response = await apiClient.post<LoginResponse>('/api/auth/login', {
      username: loginUsername,
      password,
    })
    await AsyncStorage.setItem(TOKEN_STORAGE_KEY, response.data.token)
    setToken(response.data.token)
    setUsername(response.data.username)
  }

  const logout = async () => {
    await AsyncStorage.removeItem(TOKEN_STORAGE_KEY)
    setToken(null)
    setUsername(null)
  }

  const value = useMemo(() => ({ token, username, loading, login, logout }), [token, username, loading])

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth(): AuthState {
  const ctx = useContext(AuthContext)
  if (!ctx) {
    throw new Error('useAuth, AuthProvider icinde kullanilmali')
  }
  return ctx
}
