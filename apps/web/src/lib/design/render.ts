import type { Layout } from "./layout";
import type { DesignStyle } from "./model";

/** Draws a laid-out design (ADR 0008 §1). The same code draws the preview and the download. */
export function drawDesign(ctx: CanvasRenderingContext2D, width: number, height: number, style: DesignStyle, layout: Layout) {
  ctx.save();
  ctx.clearRect(0, 0, width, height);
  if (style.background.length > 1) {
    const gradient = ctx.createLinearGradient(0, 0, 0, height);
    gradient.addColorStop(0, style.background[0]);
    gradient.addColorStop(1, style.background[1]);
    ctx.fillStyle = gradient;
  } else {
    ctx.fillStyle = style.background[0];
  }
  ctx.fillRect(0, 0, width, height);

  ctx.strokeStyle = style.accentColor;
  for (const f of layout.frames) {
    ctx.lineWidth = f.lineWidth;
    ctx.strokeRect(f.x, f.y, f.w, f.h);
  }

  ctx.textBaseline = "middle";
  for (const item of layout.items) {
    ctx.font = item.font;
    ctx.fillStyle = item.color;
    ctx.textAlign = item.align;
    ctx.fillText(item.text, item.x, item.y);
  }
  ctx.restore();
}
