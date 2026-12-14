import './globals.css';

export const metadata = {
  title: 'Zeno Browser — A better way to browse',
  description: 'A faster, more personal and seamless browsing experience for Android.',
  keywords: ['Zeno Browser', 'Android browser', 'GeckoView', 'privacy'],
  icons: { icon: '/zeno-icon.svg' },
  openGraph: { title: 'Zeno Browser', description: 'Your web, your way.', type: 'website' },
};

export default function RootLayout({ children }) {
  return <html lang="en"><body>{children}</body></html>;
}
