import { Page } from '@playwright/test';

/** What a demo photo shows: a facade, a room or a damaged spot. */
export type PhotoKind = 'facade' | 'room' | 'damage';

/**
 * A JPEG drawn in the browser for E2E tests and help screenshots (requirement 049): the demo data contain no files,
 * and a photo of a plain colour would not show what the gallery looks like.
 */
export async function demoPhoto(
  page: Page,
  name: string,
  kind: PhotoKind,
  hue = 210,
): Promise<{ name: string; mimeType: string; buffer: Buffer }> {
  const dataUrl = await page.evaluate(
    ({ kind, hue }) => {
      const canvas = document.createElement('canvas');
      canvas.width = 1200;
      canvas.height = 900;
      const g = canvas.getContext('2d')!;
      if (kind === 'facade') {
        const sky = g.createLinearGradient(0, 0, 0, 900);
        sky.addColorStop(0, `hsl(${hue}, 70%, 75%)`);
        sky.addColorStop(1, `hsl(${hue}, 60%, 92%)`);
        g.fillStyle = sky;
        g.fillRect(0, 0, 1200, 900);
        g.fillStyle = 'hsl(30, 35%, 70%)';
        g.fillRect(200, 220, 800, 600);
        g.fillStyle = 'hsl(10, 45%, 40%)';
        g.beginPath();
        g.moveTo(160, 230);
        g.lineTo(600, 60);
        g.lineTo(1040, 230);
        g.fill();
        g.fillStyle = 'hsl(205, 40%, 35%)';
        for (let row = 0; row < 3; row++) {
          for (let col = 0; col < 5; col++) {
            g.fillRect(250 + col * 150, 290 + row * 160, 90, 110);
          }
        }
        g.fillStyle = 'hsl(25, 40%, 30%)';
        g.fillRect(560, 680, 90, 140);
        g.fillStyle = 'hsl(110, 35%, 45%)';
        g.fillRect(0, 820, 1200, 80);
      } else if (kind === 'room') {
        g.fillStyle = `hsl(${hue}, 20%, 88%)`;
        g.fillRect(0, 0, 1200, 600);
        g.fillStyle = 'hsl(30, 40%, 55%)';
        g.fillRect(0, 600, 1200, 300);
        g.fillStyle = 'hsl(200, 60%, 80%)';
        g.fillRect(450, 120, 300, 280);
        g.strokeStyle = 'white';
        g.lineWidth = 16;
        g.strokeRect(450, 120, 300, 280);
        g.fillStyle = `hsl(${hue}, 30%, 45%)`;
        g.fillRect(150, 450, 380, 220);
        g.fillStyle = 'hsl(0, 0%, 96%)';
        g.fillRect(800, 380, 260, 300);
      } else {
        g.fillStyle = 'hsl(40, 15%, 85%)';
        g.fillRect(0, 0, 1200, 900);
        const stain = g.createRadialGradient(600, 420, 40, 600, 420, 320);
        stain.addColorStop(0, 'hsla(35, 45%, 35%, 0.85)');
        stain.addColorStop(1, 'hsla(35, 45%, 60%, 0)');
        g.fillStyle = stain;
        g.fillRect(0, 0, 1200, 900);
        g.strokeStyle = 'hsl(30, 20%, 30%)';
        g.lineWidth = 6;
        g.beginPath();
        g.moveTo(420, 200);
        g.lineTo(560, 380);
        g.lineTo(520, 520);
        g.lineTo(700, 700);
        g.stroke();
      }
      return canvas.toDataURL('image/jpeg', 0.85);
    },
    { kind, hue },
  );
  return {
    name,
    mimeType: 'image/jpeg',
    buffer: Buffer.from(dataUrl.split(',')[1], 'base64'),
  };
}
