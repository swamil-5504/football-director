import type { ReactNode, SVGProps } from 'react'

import { cn } from '@/lib/utils'

const LINE = { fill: 'none', stroke: '#3d6457', strokeWidth: 0.3 }
/** A full pitch in metres, attacking left to right. Children draw in the same coordinates. */
export function Pitch({ children, className, half, label, ...rest }: { children?: ReactNode; className?: string; half?: boolean; label: string } & Omit<SVGProps<SVGSVGElement>, 'children'>) {
  return (
    <svg viewBox={half ? '51 -1 56 70' : '-2 -2 109 72'} role="img" aria-label={label} className={cn('block w-full', className)} {...rest}>
      <rect x="-2" y="-2" width="109" height="72" fill="#0f2a24" />
      {[0, 2, 4, 6].map(i => <rect key={i} x={i * 15} y="0" width="15" height="68" fill="#112f28" />)}
      <g {...LINE}><rect width="105" height="68" /><path d="M52.5 0v68" /><circle cx="52.5" cy="34" r="9.15" /><rect y="13.84" width="16.5" height="40.32" /><rect x="88.5" y="13.84" width="16.5" height="40.32" /><rect y="24.84" width="5.5" height="18.32" /><rect x="99.5" y="24.84" width="5.5" height="18.32" /><path d="M16.5 26.7a9.15 9.15 0 0 1 0 14.6M88.5 26.7a9.15 9.15 0 0 0 0 14.6" /><path d="M0 30.34h-1.6v7.32H0M105 30.34h1.6v7.32H105" strokeWidth=".5" /></g>
      <g fill="#3d6457"><circle cx="52.5" cy="34" r=".5" /><circle cx="11" cy="34" r=".4" /><circle cx="94" cy="34" r=".4" /></g>
      {children}
    </svg>
  )
}
