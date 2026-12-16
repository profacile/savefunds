const hostname = window.location.hostname;

// The production proxy serves the API under /api on the same origin as Angular.
export const API_URL = ['localhost', '127.0.0.1', '[::1]'].includes(hostname)
  ? `http://${hostname}:8080`
  : '';
