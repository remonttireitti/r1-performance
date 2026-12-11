// Palvelee OTA-tiedostot sekä workers.dev-juuresta että
// bestcool.eu/r1-mittari/panel/* -reitiltä. Muita bestcool.eu-polkuja
// tämä Worker ei saa (reitti on rajattu tuohon etuliitteeseen).
const PREFIX = '/r1-mittari/panel';

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (url.pathname === PREFIX || url.pathname.startsWith(PREFIX + '/')) {
      const rest = url.pathname.slice(PREFIX.length) || '/';
      url.pathname = rest;
      return env.ASSETS.fetch(new Request(url.toString(), request));
    }
    return env.ASSETS.fetch(request);
  },
};
