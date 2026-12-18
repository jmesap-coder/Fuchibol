import { cn } from '@/lib/utils'

export function Logo({ className }: { className?: string }) {
  return (
    <span className={cn('inline-flex items-center gap-2 font-extrabold tracking-tight', className)}>
      <svg viewBox="0 0 32 32" aria-hidden className="size-7">
        <rect width="32" height="32" rx="9" className="fill-primary" />
        <circle cx="16" cy="16" r="8.5" fill="none" strokeWidth="2" className="stroke-primary-foreground" />
        <path d="M16 10.5l3.6 2.6-1.4 4.2h-4.4l-1.4-4.2z" className="fill-primary-foreground" />
      </svg>
      <span className="text-lg">
        FUCHI<span className="text-primary">BOL</span>
      </span>
    </span>
  )
}
