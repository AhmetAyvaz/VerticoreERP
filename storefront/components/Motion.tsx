'use client'

import { LazyMotion, MotionConfig, domAnimation } from 'motion/react'
import * as m from 'motion/react-m'
import type { ReactNode } from 'react'

/** bkz. PROGRESS Faz T / T17 - vitrin hareketi: tek kütüphane (motion), küçük paket (LazyMotion), işletim sistemi "hareketi azalt" tercihini dinler. */
const EASE = [0.22, 1, 0.36, 1] as const

export function MotionRoot({ children }: { children: ReactNode }) {
  return <MotionConfig reducedMotion="user"><LazyMotion features={domAnimation} strict>{children}</LazyMotion></MotionConfig>
}

/** Görünüme girince bir kez yumuşakça belirir (kaydırırken içerik "gelir", sıçramaz). */
export function Reveal({ children, delay = 0, className }: { children: ReactNode; delay?: number; className?: string }) {
  return (
    <m.div className={className} initial={{ opacity: 0, y: 16 }} whileInView={{ opacity: 1, y: 0 }} viewport={{ once: true, margin: '0px 0px -8% 0px' }} transition={{ duration: 0.4, ease: EASE, delay }}>
      {children}
    </m.div>
  )
}

/** Izgara çocukları sırayla (en çok 8 öğe gecikmeli) belirir. */
export function RevealItem({ children, index = 0 }: { children: ReactNode; index?: number }) {
  return <Reveal delay={Math.min(index, 7) * 0.04}>{children}</Reveal>
}

/** Sepet sayısı değişince rozet kısa bir "pop" yapar. */
export function CartBadge({ count }: { count: number }) {
  if (count < 1) return null
  return <m.span key={count} className="cart-badge" initial={{ scale: 0.6 }} animate={{ scale: 1 }} transition={{ type: 'spring', stiffness: 500, damping: 18 }}>{count}</m.span>
}
