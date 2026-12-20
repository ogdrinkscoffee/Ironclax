import QRCode from 'qrcode';

export interface QrMatrix {
  /** Module count per side, excluding the quiet zone. */
  moduleCount: number;
  /** Quiet-zone padding in modules around the QR matrix. */
  margin: number;
  /** Total SVG viewBox side length (`moduleCount + margin * 2`). */
  viewBoxSize: number;
  /** Compact SVG path drawing all dark modules in a single node. */
  pathData: string;
  /** Raw boolean matrix (true = dark module) for testing and inspection. */
  modules: boolean[][];
}

export function buildQrMatrix(payload: string, margin = 2): QrMatrix {
  const trimmed = payload.trim();
  if (!trimmed) {
    throw new Error('QR payload cannot be empty.');
  }
  const safeMargin = Number.isInteger(margin) && margin >= 0 ? margin : 2;
  const qr = QRCode.create(trimmed, { errorCorrectionLevel: 'M' });
  const moduleCount = qr.modules.size;
  const modules: boolean[][] = [];
  const pathSegments: string[] = [];

  for (let y = 0; y < moduleCount; y++) {
    const row: boolean[] = [];
    for (let x = 0; x < moduleCount; x++) {
      const dark = Boolean(qr.modules.get(x, y));
      row.push(dark);
      if (dark) {
        pathSegments.push(`M${x + safeMargin},${y + safeMargin}h1v1h-1z`);
      }
    }
    modules.push(row);
  }

  return {
    moduleCount,
    margin: safeMargin,
    viewBoxSize: moduleCount + safeMargin * 2,
    pathData: pathSegments.join(''),
    modules,
  };
}
