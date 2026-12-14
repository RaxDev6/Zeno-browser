import { NextResponse } from 'next/server';

const repo = 'RaxDev6/Zeno-browser';
const fallback = {
  version: 'Latest release', date: null, size: 'ARM64 APK',
  downloadUrl: `https://github.com/${repo}/releases`, name: 'Zeno Browser',
};

export async function GET() {
  try {
    const headers = { Accept: 'application/vnd.github+json', 'X-GitHub-Api-Version': '2022-11-28' };
    if (process.env.GITHUB_TOKEN) headers.Authorization = `Bearer ${process.env.GITHUB_TOKEN}`;
    const response = await fetch(`https://api.github.com/repos/${repo}/releases/latest`, { headers, next: { revalidate: 300 } });
    if (!response.ok) throw new Error(`GitHub returned ${response.status}`);
    const release = await response.json();
    const arm = release.assets?.find((asset) => /arm64|aarch64/i.test(asset.name) && /\.apk$/i.test(asset.name))
      || release.assets?.find((asset) => /\.apk$/i.test(asset.name));
    return NextResponse.json({
      version: release.tag_name || release.name || 'Latest release',
      date: release.published_at ? new Date(release.published_at).toISOString() : null,
      size: arm ? `${(arm.size / 1024 / 1024).toFixed(1)} MB` : 'APK',
      downloadUrl: arm?.browser_download_url || release.html_url,
      assetName: arm?.name || null,
      name: release.name || 'Zeno Browser',
    });
  } catch (error) {
    return NextResponse.json({ ...fallback, error: 'Release data unavailable' }, { status: 200 });
  }
}
