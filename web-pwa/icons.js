// Material-style crisp vector icons matching Android WorkPayIcons (rounded / outlined / filled)

export function iconSvg(name, style = 'rounded', size = 18, extraClass = '') {
  const isFilled = style === 'filled';
  const strokeW = style === 'outlined' ? '1.75' : '2.1';
  const cap = style === 'outlined' ? 'square' : 'round';
  const join = style === 'outlined' ? 'miter' : 'round';
  const fill = isFilled ? 'currentColor' : 'none';
  const cut = isFilled ? 'var(--surface, #ffffff)' : 'currentColor';

  const defs = {
    today: `<rect x="3" y="4" width="18" height="17" rx="${style === 'outlined' ? 2 : 3.5}" fill="${fill}" stroke="currentColor" stroke-width="${strokeW}"/><path d="M8 2.5v3M16 2.5v3M3 9.5h18" stroke="${cut}" stroke-width="${strokeW}" stroke-linecap="${cap}"/><rect x="7" y="13" width="4" height="4" rx="1" fill="${cut}"/>`,
    schedule: `<rect x="3" y="4" width="18" height="17" rx="${style === 'outlined' ? 2 : 3.5}" fill="${fill}" stroke="currentColor" stroke-width="${strokeW}"/><path d="M8 2.5v3M16 2.5v3M3 9.5h18" stroke="${cut}" stroke-width="${strokeW}" stroke-linecap="${cap}"/><path d="M8 14h2M12 14h4M8 17.5h4" stroke="${cut}" stroke-width="${strokeW}" stroke-linecap="${cap}"/>`,
    payroll: `<rect x="2.5" y="5" width="19" height="14" rx="${style === 'outlined' ? 2 : 3}" fill="${fill}" stroke="currentColor" stroke-width="${strokeW}"/><circle cx="12" cy="12" r="2.8" fill="none" stroke="${cut}" stroke-width="${strokeW}"/><path d="M6 9v6M18 9v6" stroke="${cut}" stroke-width="${strokeW}" stroke-linecap="${cap}"/>`,
    jobs: `<path d="M9 6V4.2A1.2 1.2 0 0 1 10.2 3h3.6A1.2 1.2 0 0 1 15 4.2V6" stroke="currentColor" stroke-width="${strokeW}"/><rect x="3" y="6.5" width="18" height="14" rx="${style === 'outlined' ? 2 : 3}" fill="${fill}" stroke="currentColor" stroke-width="${strokeW}"/><path d="M3 12h18" stroke="${cut}" stroke-width="${strokeW}"/>`,
    plus: `<path d="M12 5v14M5 12h14" stroke="currentColor" stroke-width="${strokeW}" stroke-linecap="${cap}"/>`,
    check: `<path d="m5 12.5 4.5 4.5L19 7.5" stroke="currentColor" stroke-width="${strokeW}" stroke-linecap="${cap}" stroke-linejoin="${join}"/>`,
    checkCircle: `<circle cx="12" cy="12" r="9.5" fill="${fill}" stroke="currentColor" stroke-width="${strokeW}"/><path d="m8.2 12.2 2.6 2.6 5-5.2" stroke="${cut}" stroke-width="${strokeW}" stroke-linecap="${cap}" stroke-linejoin="${join}"/>`,
    warning: `<path d="M12 3.5 2.8 19.5h18.4L12 3.5Z" fill="${fill}" stroke="currentColor" stroke-width="${strokeW}" stroke-linejoin="round"/><path d="M12 9.5v4.5M12 16.8v.4" stroke="${cut}" stroke-width="${strokeW}" stroke-linecap="round"/>`,
    edit: `<path d="M15.2 4.8a2.1 2.1 0 0 1 3 3L8.5 17.5 4 19l1.5-4.5 9.7-9.7Z" fill="${fill}" stroke="currentColor" stroke-width="${strokeW}" stroke-linejoin="round"/>`,
    delete: `<path d="M4 7h16M9.5 4h5M6.5 7l1 13h9l1-13" fill="none" stroke="currentColor" stroke-width="${strokeW}" stroke-linecap="${cap}" stroke-linejoin="${join}"/>`,
    lock: `<rect x="5" y="10" width="14" height="10" rx="2.5" fill="${fill}" stroke="currentColor" stroke-width="${strokeW}"/><path d="M8 10V7.5a4 4 0 0 1 8 0V10" stroke="currentColor" stroke-width="${strokeW}" stroke-linecap="${cap}"/><circle cx="12" cy="15" r="1.3" fill="${cut}"/>`,
    bell: `<path d="M18 9a6 6 0 1 0-12 0c0 5-2 6.5-2 6.5h16s-2-1.5-2-6.5Z" fill="${fill}" stroke="currentColor" stroke-width="${strokeW}" stroke-linejoin="round"/><path d="M10 19a2 2 0 0 0 4 0" stroke="currentColor" stroke-width="${strokeW}" stroke-linecap="round"/>`,
    alarm: `<circle cx="12" cy="13" r="8" fill="${fill}" stroke="currentColor" stroke-width="${strokeW}"/><path d="M12 9v4l2.5 1.8M5 4 3 6.5M19 4l2 2.5" stroke="${isFilled ? 'currentColor' : 'currentColor'}" stroke-width="${strokeW}" stroke-linecap="round"/><path d="M12 9v4l2.5 1.8" stroke="${cut}" stroke-width="${strokeW}" stroke-linecap="round"/>`,
    sparkles: `<path d="m12 3 1.7 4.8L18.5 9.5l-4.8 1.7L12 16l-1.7-4.8L5.5 9.5l4.8-1.7L12 3Z" fill="${fill}" stroke="currentColor" stroke-width="${strokeW}" stroke-linejoin="round"/><path d="M19 16v3M17.5 17.5h3" stroke="currentColor" stroke-width="${strokeW}" stroke-linecap="round"/>`,
    palette: `<path d="M12 3a9 9 0 1 0 0 18h1.5a2 2 0 0 0 1.8-2.9c-.4-.8.2-1.6 1.1-1.6H18a3 3 0 0 0 3-3A9.5 9.5 0 0 0 12 3Z" fill="${fill}" stroke="currentColor" stroke-width="${strokeW}"/><circle cx="8" cy="10" r="1.1" fill="${cut}"/><circle cx="12" cy="7.5" r="1.1" fill="${cut}"/><circle cx="16" cy="10" r="1.1" fill="${cut}"/><circle cx="8.5" cy="14.5" r="1.1" fill="${cut}"/>`,
    chevronLeft: `<path d="m14.5 6-6 6 6 6" stroke="currentColor" stroke-width="${strokeW}" stroke-linecap="${cap}" stroke-linejoin="${join}"/>`,
    chevronRight: `<path d="m9.5 6 6 6-6 6" stroke="currentColor" stroke-width="${strokeW}" stroke-linecap="${cap}" stroke-linejoin="${join}"/>`,
    download: `<path d="M12 4v11m0 0-4-4m4 4 4-4M4 18.5h16" stroke="currentColor" stroke-width="${strokeW}" stroke-linecap="${cap}" stroke-linejoin="${join}"/>`,
    upload: `<path d="M12 15V4m0 0-4 4m4-4 4 4M4 18.5h16" stroke="currentColor" stroke-width="${strokeW}" stroke-linecap="${cap}" stroke-linejoin="${join}"/>`,
    camera: `<path d="M4 8.5A2.5 2.5 0 0 1 6.5 6H8l1.5-2h5L16 6h1.5A2.5 2.5 0 0 1 20 8.5v9A2.5 2.5 0 0 1 17.5 20h-11A2.5 2.5 0 0 1 4 17.5v-9Z" fill="${fill}" stroke="currentColor" stroke-width="${strokeW}" stroke-linejoin="round"/><circle cx="12" cy="12.8" r="3.2" fill="none" stroke="${cut}" stroke-width="${strokeW}"/>`,
    rotate: `<path d="M20 12a8 8 0 1 1-2.3-5.6L20 8.5M20 4v4.5h-4.5" stroke="currentColor" stroke-width="${strokeW}" stroke-linecap="${cap}" stroke-linejoin="${join}"/>`,
    wallpaper: `<rect x="6" y="2.5" width="12" height="19" rx="2.5" fill="${fill}" stroke="currentColor" stroke-width="${strokeW}"/><path d="M9 7h6M8.5 11.5h7v5h-7z" stroke="${cut}" stroke-width="${strokeW}" stroke-linejoin="round"/>`,
    clock: `<circle cx="12" cy="12" r="9" fill="${fill}" stroke="currentColor" stroke-width="${strokeW}"/><path d="M12 7.5V12l3 2" stroke="${cut}" stroke-width="${strokeW}" stroke-linecap="${cap}"/>`,
    close: `<path d="m6 6 12 12M18 6 6 18" stroke="currentColor" stroke-width="${strokeW}" stroke-linecap="${cap}"/>`
  };

  return `<svg class="wp-icon ${extraClass}" width="${size}" height="${size}" viewBox="0 0 24 24" fill="none" aria-hidden="true">${defs[name] || ''}</svg>`;
}
