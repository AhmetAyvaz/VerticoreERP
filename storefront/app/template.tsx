import type { ReactNode } from 'react'

/** Her gezinmede içerik hafifçe soluklaşarak gelir. Saf CSS (.page-in): JS yüklenmeden de içerik görünür kalır, hareketi azalt tercihinde kapanır. */
export default function Template({ children }: { children: ReactNode }) {
  return <div className="page-in">{children}</div>
}
