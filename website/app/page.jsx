'use client';

import { useEffect, useState } from 'react';

const repoUrl = 'https://github.com/RaxDev6/Zeno-browser';

function Logo({ className = '' }) { return <img className={`logo ${className}`} src="/zeno-icon.svg" alt="" />; }
function Arrow() { return <span aria-hidden="true">↗</span>; }

const features = [
  { n: '01', title: 'Speed, without the noise', copy: 'A focused foundation that keeps pages feeling instant and your attention where it belongs.', icon: '↯' },
  { n: '02', title: 'Privacy by default', copy: 'Browse with fewer trackers, less clutter and more control over the way your data moves.', icon: '◉' },
  { n: '03', title: 'Make it yours', copy: 'Shape the browser around your rhythm with a clean interface and thoughtful customization.', icon: '✦' },
  { n: '04', title: 'Powered by GeckoView', copy: 'Built on Mozilla’s trusted engine for a modern, compatible Android web experience.', icon: '◌' },
  { n: '05', title: 'Ad-free browsing', copy: 'Stay in the flow with a cleaner web, fewer distractions and pages that feel lighter from the first tap.', icon: '⊘' },
];

function formatDate(value) {
  if (!value) return 'Latest release';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  return new Intl.DateTimeFormat('en', { month: 'short', day: 'numeric', year: 'numeric' }).format(date);
}

export default function Home() {
  const [release, setRelease] = useState(null);
  useEffect(() => { fetch('/api/release').then((r) => r.json()).then(setRelease).catch(() => {}); }, []);
  const download = release?.downloadUrl || 'https://github.com/RaxDev6/Zeno-browser/releases';

  return <main>
    <nav className="nav shell">
      <a href="#top" className="brand"><Logo /><span>Zeno</span></a>
      <div className="nav-links"><a href="#experience">Experience</a><a href="#features">Why Zeno</a><a href={repoUrl} target="_blank" rel="noreferrer">GitHub <Arrow /></a></div>
      <a className="nav-download" href={download}>Download <Arrow /></a>
    </nav>

    <section id="top" className="hero shell">
      <div className="hero-copy">
        <div className="eyebrow"><span className="pulse" /> Built for the way you browse</div>
        <h1>A better way<br /><em>to browse.</em></h1>
        <p className="hero-sub">Your web, your way. Experience a faster, more personal and seamless browsing experience.</p>
        <div className="hero-actions"><a className="button primary" href={download}>Download for Android <Arrow /></a><a className="button ghost" href={repoUrl} target="_blank" rel="noreferrer">Explore on GitHub <Arrow /></a></div>
        <div className="release-meta"><span>Latest build</span><strong>{release?.version || 'Fetching release…'}</strong><i /> <span>{release ? formatDate(release.date) : 'From GitHub'}</span><b>ARM64</b></div>
      </div>
      <div className="hero-art" aria-label="Zeno app icon">
        <div className="orbit orbit-one" /><div className="orbit orbit-two" /><div className="hero-glow" /><Logo className="hero-logo" />
        <div className="art-note note-top"><span>01</span><small>CALM<br />COMPUTING</small></div>
        <div className="art-note note-bottom"><span>ZEN / 01</span><small>THE WEB,<br />REFINED.</small></div>
      </div>
    </section>

    <section id="experience" className="showcase shell">
      <div className="section-head"><div><span className="kicker">The Zeno experience</span><h2>Less browser.<br /><span>More you.</span></h2></div><p>A quiet, considered space for everything you want to do online. Zeno gets out of the way, so the web can come through.</p></div>
      <div className="browser-stage"><div className="browser-window window-back"><div className="window-bar"><span /><span /><span /><label>zeno://focus</label></div><div className="back-content"><div /><div /><div /></div></div><div className="browser-window window-front"><div className="window-bar"><span /><span /><span /><label><Logo /> zeno</label></div><div className="browser-body"><aside><Logo /><div className="side-line active" /><div className="side-line" /><div className="side-line" /><div className="side-line" /></aside><div className="page-preview"><div className="preview-top"><span>Thursday, 14 December</span><span>09:41</span></div><h3>Good morning,<br /><em>stay curious.</em></h3><div className="preview-grid"><div className="preview-card warm"><small>READING LIST</small><strong>Ideas worth<br />returning to</strong><span>12 saved articles ↗</span></div><div className="preview-card dark"><small>FOCUS MODE</small><strong>In the zone</strong><span>2h 18m today</span></div></div></div></div></div></div>
    </section>

    <section id="features" className="features shell"><div className="section-head feature-head"><div><span className="kicker">Designed with intent</span><h2>Everything you need.<br /><span>Nothing you don’t.</span></h2></div></div><div className="feature-list">{features.map((feature) => <article className="feature" key={feature.n}><div className="feature-n">{feature.n}</div><div className="feature-icon">{feature.icon}</div><div><h3>{feature.title}</h3><p>{feature.copy}</p></div><Arrow /></article>)}</div></section>

    <section className="download shell"><div className="download-inner"><div className="download-mark"><Logo /></div><div><span className="kicker">Your next browser</span><h2>Come find your<br /><em>quiet online.</em></h2><p>Available now for Android devices with ARM64 support.</p><a className="button light" href={download}>Get Zeno for Android <Arrow /></a></div><div className="download-data"><span>VERSION</span><strong>{release?.version || 'Latest'}</strong><span>FILE SIZE</span><strong>{release?.size || 'ARM64 APK'}</strong><span>RELEASED</span><strong>{release ? formatDate(release.date) : 'On GitHub'}</strong></div></div></section>

    <footer className="footer shell"><a href="#top" className="brand"><Logo /><span>Zeno</span></a><span>Browse with intention.</span><div><a href={repoUrl} target="_blank" rel="noreferrer">GitHub <Arrow /></a><a href="#top">Back to top ↑</a></div></footer>
  </main>;
}
