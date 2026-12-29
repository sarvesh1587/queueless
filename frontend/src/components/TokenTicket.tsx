/** Decorative paper queue token for the signed-out pages. It shows no real queue data. */
export function TokenTicket({ className }: { className?: string }) {
  return (
    <svg aria-hidden viewBox="0 0 820 900" preserveAspectRatio="xMidYMid slice" className={className}>
      <circle cx="640" cy="250" r="470" fill="#451b4c" />
      <circle cx="640" cy="250" r="310" fill="#572460" />
      <g transform="rotate(-9 420 450)">
        <path d={outline} transform="translate(22 30)" fill="#1f0a23" />
        <path d={outline} className="fill-signal" />
        <path d="M182 436h496" className="stroke-accent" strokeWidth="4" strokeDasharray="3 14" strokeLinecap="round" />
        <g className="fill-accent">
          <text x="182" y="336" fontSize="30" fontWeight="700">
            Your token
          </text>
          <text x="182" y="376" fontSize="25" fontWeight="500">
            We will call this number
          </text>
          <text x="172" y="630" fontSize="190" fontWeight="800" textLength="510" lengthAdjust="spacingAndGlyphs">
            A-17
          </text>
        </g>
      </g>
    </svg>
  )
}

const outline =
  'M150 262h560a22 22 0 0 1 22 22v112a40 40 0 0 0 0 80v170a22 22 0 0 1-22 22H150a22 22 0 0 1-22-22V476a40 40 0 0 0 0-80V284a22 22 0 0 1 22-22z'
