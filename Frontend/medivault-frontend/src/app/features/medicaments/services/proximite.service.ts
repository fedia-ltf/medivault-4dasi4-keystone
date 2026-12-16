import { Injectable } from '@angular/core';
import { gouvernoratDe } from '../models/gouvernorats';

// ---------------------------------------------------------------------------
// « Les plus proches » : la position de la personne et celle des pharmacies, puis la distance à vol d'oiseau.
//  - Votre position : GPS du navigateur (elle reste dans le navigateur, elle n'est envoyée à aucun serveur).
//  - Une pharmacie : son adresse est cherchée dans OpenStreetMap (Nominatim, gratuit, sans clé) ;
//    si l'adresse est introuvable ou si le réseau ne répond pas, on prend le centre de sa ville,
//    puis celui de son gouvernorat (coordonnées intégrées ci-dessous) : le tri fonctionne toujours.
//  Les coordonnées trouvées sont gardées dans le navigateur pour ne pas les redemander.
// ---------------------------------------------------------------------------

export interface Point { lat: number; lon: number; }
export type Precision = 'adresse' | 'ville' | 'region';
export interface PointPharmacie extends Point { precision: Precision; }

/** Centres des villes courantes et des chefs-lieux des 24 gouvernorats */
const CENTRES: Record<string, Point> = {
  'tunis': { lat: 36.8065, lon: 10.1815 }, 'la marsa': { lat: 36.8782, lon: 10.3247 }, 'marsa': { lat: 36.8782, lon: 10.3247 },
  'carthage': { lat: 36.8528, lon: 10.3233 }, 'sidi bou said': { lat: 36.8687, lon: 10.3417 }, 'la goulette': { lat: 36.8181, lon: 10.305 },
  'le bardo': { lat: 36.8092, lon: 10.14 }, 'bardo': { lat: 36.8092, lon: 10.14 }, 'el menzah': { lat: 36.8404, lon: 10.1708 },
  'menzah': { lat: 36.8404, lon: 10.1708 }, 'el manar': { lat: 36.8429, lon: 10.1622 }, 'manar': { lat: 36.8429, lon: 10.1622 },
  'le kram': { lat: 36.8333, lon: 10.3167 }, 'ariana': { lat: 36.8665, lon: 10.1647 }, 'la soukra': { lat: 36.8758, lon: 10.2214 },
  'ennasr': { lat: 36.8586, lon: 10.1597 }, 'ben arous': { lat: 36.7531, lon: 10.2189 }, 'rades': { lat: 36.7681, lon: 10.2753 },
  'ezzahra': { lat: 36.7439, lon: 10.3083 }, 'hammam lif': { lat: 36.7297, lon: 10.3378 }, 'manouba': { lat: 36.8101, lon: 10.0956 },
  'la manouba': { lat: 36.8101, lon: 10.0956 }, 'nabeul': { lat: 36.4561, lon: 10.7376 }, 'hammamet': { lat: 36.4, lon: 10.6167 },
  'kelibia': { lat: 36.8475, lon: 11.0939 }, 'zaghouan': { lat: 36.4029, lon: 10.1429 }, 'bizerte': { lat: 37.2744, lon: 9.8739 },
  'beja': { lat: 36.7256, lon: 9.1817 }, 'jendouba': { lat: 36.5011, lon: 8.7802 }, 'tabarka': { lat: 36.9544, lon: 8.7581 },
  'le kef': { lat: 36.1742, lon: 8.7049 }, 'kef': { lat: 36.1742, lon: 8.7049 }, 'siliana': { lat: 36.0849, lon: 9.3708 },
  'sousse': { lat: 35.8256, lon: 10.636 }, 'monastir': { lat: 35.777, lon: 10.8262 }, 'mahdia': { lat: 35.5047, lon: 11.0622 },
  'sfax': { lat: 34.7406, lon: 10.7603 }, 'kairouan': { lat: 35.6781, lon: 10.0963 }, 'kasserine': { lat: 35.1676, lon: 8.8365 },
  'sidi bouzid': { lat: 35.0382, lon: 9.4849 }, 'gabes': { lat: 33.8815, lon: 10.0982 }, 'medenine': { lat: 33.3549, lon: 10.5055 },
  'djerba': { lat: 33.875, lon: 10.8575 }, 'houmt souk': { lat: 33.875, lon: 10.8575 }, 'zarzis': { lat: 33.5039, lon: 11.1122 },
  'tataouine': { lat: 32.9297, lon: 10.4518 }, 'gafsa': { lat: 34.425, lon: 8.7842 }, 'tozeur': { lat: 33.9197, lon: 8.1335 },
  'kebili': { lat: 33.7044, lon: 8.969 }
};

const normaliser = (s: string) => s.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().replace(/[-']/g, ' ').replace(/\s+/g, ' ').trim();
const CLE = 'mv.geo.';

@Injectable({ providedIn: 'root' })
export class ProximiteService {
  private file: Promise<unknown> = Promise.resolve();   // une demande à la fois vers OpenStreetMap (règle d'usage : 1 par seconde)

  /** Liste des gouvernorats proposés quand la localisation est refusée */
  readonly gouvernorats = ['Ariana', 'Béja', 'Ben Arous', 'Bizerte', 'Gabès', 'Gafsa', 'Jendouba', 'Kairouan', 'Kasserine', 'Kébili',
    'Le Kef', 'Mahdia', 'Manouba', 'Médenine', 'Monastir', 'Nabeul', 'Sfax', 'Sidi Bouzid', 'Siliana', 'Sousse', 'Tataouine', 'Tozeur', 'Tunis', 'Zaghouan'];

  /** Votre position (GPS du navigateur). Message clair si elle est refusée ou introuvable. */
  maPosition(): Promise<Point & { precisionM: number }> {
    return new Promise((ok, ko) => {
      if (!('geolocation' in navigator)) { ko(new Error('indisponible')); return; }
      navigator.geolocation.getCurrentPosition(
        p => ok({ lat: p.coords.latitude, lon: p.coords.longitude, precisionM: Math.round(p.coords.accuracy) }),
        e => ko(new Error(e.code === e.PERMISSION_DENIED ? 'refusee' : 'introuvable')),
        { enableHighAccuracy: false, timeout: 12000, maximumAge: 5 * 60 * 1000 }
      );
    });
  }

  /** Centre d'un gouvernorat (quand la personne choisit sa région au lieu d'utiliser le GPS) */
  centre(nom: string): Point | null {
    return CENTRES[normaliser(nom)] ?? null;
  }

  /** Coordonnées d'une pharmacie : adresse exacte si possible, sinon centre de la ville, sinon du gouvernorat */
  async coordonnees(adresse: string | undefined, ville: string | undefined): Promise<PointPharmacie | null> {
    const requete = [adresse, ville, 'Tunisie'].filter(Boolean).join(', ');
    const cle = CLE + normaliser(requete);
    const enCache = localStorage.getItem(cle);
    if (enCache) { try { return JSON.parse(enCache); } catch { /* on recalcule */ } }

    let point: PointPharmacie | null = adresse ? await this.chercher(requete) : null;
    if (!point && ville) {
      const c = CENTRES[normaliser(ville)] ?? CENTRES[normaliser(gouvernoratDe(ville))];
      if (c) point = { ...c, precision: CENTRES[normaliser(ville)] ? 'ville' : 'region' };
    }
    if (point && point.precision === 'adresse') localStorage.setItem(cle, JSON.stringify(point));   // seuls les résultats exacts sont gardés
    return point;
  }

  /** Distance à vol d'oiseau, en kilomètres (formule de haversine) */
  distanceKm(a: Point, b: Point): number {
    const R = 6371, rad = (x: number) => (x * Math.PI) / 180;
    const dLat = rad(b.lat - a.lat), dLon = rad(b.lon - a.lon);
    const h = Math.sin(dLat / 2) ** 2 + Math.cos(rad(a.lat)) * Math.cos(rad(b.lat)) * Math.sin(dLon / 2) ** 2;
    return 2 * R * Math.asin(Math.sqrt(h));
  }

  // Recherche OpenStreetMap (Nominatim), une à la fois, avec un délai max de 6 s ; null si rien d'assez précis
  private chercher(requete: string): Promise<PointPharmacie | null> {
    const tache = this.file.then(async () => {
      const arret = new AbortController();
      const minuteur = setTimeout(() => arret.abort(), 6000);
      try {
        const url = `https://nominatim.openstreetmap.org/search?format=jsonv2&limit=1&countrycodes=tn&accept-language=fr&q=${encodeURIComponent(requete)}`;
        const r = await fetch(url, { signal: arret.signal });
        const d = (await r.json()) as { lat: string; lon: string; addresstype?: string; type?: string }[];
        if (!d.length) return null;
        const t = d[0].addresstype ?? d[0].type ?? '';
        const largeur = ['state', 'province', 'region', 'country', 'county'].includes(t);
        if (largeur) return null;                                       // trop vague : on préfère le centre de la ville
        const quartier = ['city', 'town', 'village', 'suburb', 'municipality', 'neighbourhood', 'quarter'].includes(t);
        return { lat: +d[0].lat, lon: +d[0].lon, precision: quartier ? 'ville' : 'adresse' } as PointPharmacie;
      } catch {
        return null;                                                    // réseau absent ou trop lent : repli sur le centre de la ville
      } finally {
        clearTimeout(minuteur);
        await new Promise(r => setTimeout(r, 1100));                    // politesse envers le service gratuit
      }
    });
    this.file = tache.catch(() => null);
    return tache;
  }
}
