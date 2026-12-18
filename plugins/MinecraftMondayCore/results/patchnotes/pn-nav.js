// Left / right arrow keys open the previous (older) / next (newer) patch notes.
document.addEventListener('keydown', function (e) {
  if (e.altKey || e.ctrlKey || e.metaKey || e.shiftKey) return;
  var t = e.target;
  if (t && (t.isContentEditable || /^(INPUT|TEXTAREA|SELECT)$/.test(t.tagName))) return;
  var a = document.querySelector(e.key === 'ArrowLeft' ? '.pn-pager .prev' : e.key === 'ArrowRight' ? '.pn-pager .next' : null);
  if (a) location.href = a.href;
});
