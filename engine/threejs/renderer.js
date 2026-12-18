window.__IVY_READY__ = false;
window.__IVY_ERROR__ = null;

try {
  const { createIvyScene } = await import("./scene.js");
  const canvas = document.querySelector("#frame");
  if (!canvas) throw new Error("Renderer canvas #frame was not found.");

  const engine = createIvyScene(canvas, { width: 432, height: 768 });
  window.__IVY_RENDER_FRAME__ = (scene, index, progress, frame) =>
    engine.render(scene, index, progress, frame);

  window.__IVY_READY__ = true;
} catch (error) {
  window.__IVY_ERROR__ = error?.stack || String(error);
  console.error("Ivy Clips renderer startup failed:", window.__IVY_ERROR__);
}
