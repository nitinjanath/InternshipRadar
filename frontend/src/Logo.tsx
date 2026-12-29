/** The radar mark: two rings and a sweep. Uses currentColor, so CSS decides its colour. */
export default function Logo({ size = 26 }: { size?: number }) {
  return (
    <svg width={size} height={size} viewBox="0 0 32 32" fill="none" aria-hidden="true">
      <circle cx="16" cy="16" r="13" stroke="currentColor" strokeWidth="2.5" opacity="0.35" />
      <circle cx="16" cy="16" r="7.5" stroke="currentColor" strokeWidth="2.5" opacity="0.6" />
      <path d="M16 16 L16 3 A13 13 0 0 1 27.3 9.5 Z" fill="currentColor" opacity="0.85" />
      <circle cx="16" cy="16" r="2.5" fill="currentColor" />
      <circle cx="22.5" cy="11" r="1.8" fill="currentColor" />
    </svg>
  )
}
