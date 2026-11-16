import '@testing-library/jest-dom/vitest'

// jsdom에는 <dialog>의 showModal/close가 없다 (BottomSheet용 최소 대체)
if (!HTMLDialogElement.prototype.showModal) {
  HTMLDialogElement.prototype.showModal = function () {
    this.open = true
  }
  HTMLDialogElement.prototype.close = function () {
    this.open = false
  }
}
