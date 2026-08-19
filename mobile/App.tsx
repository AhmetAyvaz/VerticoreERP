import { ActivityIndicator, View } from 'react-native'
import { AuthProvider, useAuth } from './src/auth/AuthContext'
import { LoginScreen } from './src/screens/LoginScreen'
import { VanSalesScreen } from './src/screens/VanSalesScreen'

/**
 * bkz. serp-spec.md SS15 ek gorev 17: React Native mobil iskeleti,
 * Sicak Satis (Van Sales) ekrani oncelikli. Faz 1 bu iskeletinde tek
 * ekran (giris + sicak satis) bulunur; navigasyon (React Navigation)
 * kurulu oldugundan yeni ekranlar kolayca eklenebilir.
 */
function Root() {
  const { token, loading } = useAuth()
  if (loading) {
    return (
      <View style={{ flex: 1, justifyContent: 'center', alignItems: 'center' }}>
        <ActivityIndicator size="large" />
      </View>
    )
  }
  return token ? <VanSalesScreen /> : <LoginScreen />
}

export default function App() {
  return (
    <AuthProvider>
      <Root />
    </AuthProvider>
  )
}
