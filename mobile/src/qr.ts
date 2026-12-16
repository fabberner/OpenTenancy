import jsQR from 'jsqr';

/**
 * Scans a QR code with the camera of the device inside the app's page (requirement 120): the video of the back
 * camera is drawn into a canvas and decoded by jsQR (Apache-2.0), so the app needs no proprietary scanning library.
 * Resolves with the text of the first code, or null when cancelled.
 */
export async function scanQrCode(
  video: HTMLVideoElement,
  cancelled: AbortSignal,
): Promise<string | null> {
  const stream = await navigator.mediaDevices.getUserMedia({
    video: { facingMode: 'environment' },
    audio: false,
  });
  video.srcObject = stream;
  video.setAttribute('playsinline', 'true');
  await video.play();
  const canvas = document.createElement('canvas');
  const context = canvas.getContext('2d', { willReadFrequently: true });
  try {
    while (!cancelled.aborted) {
      await new Promise((resolve) => requestAnimationFrame(resolve));
      if (!context || video.readyState < video.HAVE_ENOUGH_DATA) {
        continue;
      }
      canvas.width = video.videoWidth;
      canvas.height = video.videoHeight;
      context.drawImage(video, 0, 0, canvas.width, canvas.height);
      const image = context.getImageData(0, 0, canvas.width, canvas.height);
      const code = jsQR(image.data, image.width, image.height, { inversionAttempts: 'dontInvert' });
      if (code?.data) {
        return code.data;
      }
    }
    return null;
  } finally {
    stream.getTracks().forEach((track) => track.stop());
    video.srcObject = null;
  }
}
