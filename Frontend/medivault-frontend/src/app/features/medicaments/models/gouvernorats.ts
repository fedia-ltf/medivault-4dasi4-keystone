// Les 24 gouvernorats de Tunisie, et les villes courantes de chacun : permet de filtrer les pharmacies par région
// à partir de la ville enregistrée dans leur compte. Une ville inconnue garde son propre nom.

const VILLES: Record<string, string[]> = {
  'Tunis': ['tunis', 'la marsa', 'marsa', 'carthage', 'le bardo', 'bardo', 'la goulette', 'goulette', 'el menzah', 'menzah', 'el manar', 'manar', 'lac', 'les berges du lac', 'sidi bou said', 'el omrane', 'cite el khadra', 'el ouardia', 'sijoumi', 'le kram', 'kram'],
  'Ariana': ['ariana', 'la soukra', 'soukra', 'raoued', 'ennasr', 'el nasr', 'mnihla', 'kalaat el andalous', 'sidi thabet', 'borj louzir', 'ghazela'],
  'Ben Arous': ['ben arous', 'ezzahra', 'hammam lif', 'hammam chott', 'rades', 'megrine', 'mourouj', 'el mourouj', 'fouchana', 'mohamedia', 'boumhel'],
  'Manouba': ['manouba', 'la manouba', 'oued ellil', 'douar hicher', 'tebourba', 'mornaguia', 'den den', 'denden'],
  'Nabeul': ['nabeul', 'hammamet', 'kelibia', 'korba', 'menzel temime', 'grombalia', 'soliman', 'dar chaabane', 'beni khiar'],
  'Zaghouan': ['zaghouan', 'el fahs', 'nadhour'],
  'Bizerte': ['bizerte', 'menzel bourguiba', 'mateur', 'ras jebel', 'menzel jemil'],
  'Béja': ['beja', 'medjez el bab', 'testour', 'nefza'],
  'Jendouba': ['jendouba', 'tabarka', 'ain draham', 'bou salem'],
  'Le Kef': ['le kef', 'kef', 'dahmani', 'tajerouine'],
  'Siliana': ['siliana', 'makthar', 'gaafour'],
  'Sousse': ['sousse', 'hammam sousse', 'msaken', 'akouda', 'kalaa kebira', 'enfidha', 'port el kantaoui'],
  'Monastir': ['monastir', 'moknine', 'ksar hellal', 'jemmal', 'teboulba', 'sahline', 'bekalta'],
  'Mahdia': ['mahdia', 'el jem', 'ksour essef', 'chebba'],
  'Sfax': ['sfax', 'sakiet ezzit', 'sakiet eddaier', 'thyna', 'el ain', 'mahres', 'jebeniana', 'kerkennah'],
  'Kairouan': ['kairouan', 'haffouz', 'sbikha', 'oueslatia'],
  'Kasserine': ['kasserine', 'sbeitla', 'feriana', 'thala'],
  'Sidi Bouzid': ['sidi bouzid', 'regueb', 'meknassy', 'jilma'],
  'Gabès': ['gabes', 'mareth', 'el hamma', 'matmata'],
  'Médenine': ['medenine', 'djerba', 'houmt souk', 'midoun', 'zarzis', 'ben gardane'],
  'Tataouine': ['tataouine', 'ghomrassen', 'remada'],
  'Gafsa': ['gafsa', 'metlaoui', 'redeyef', 'el ksar'],
  'Tozeur': ['tozeur', 'nefta', 'degache'],
  'Kébili': ['kebili', 'douz', 'souk lahad']
};

const normaliser = (s: string) => s.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().replace(/[-']/g, ' ').replace(/\s+/g, ' ').trim();

const INDEX = new Map<string, string>();
Object.entries(VILLES).forEach(([gouv, villes]) => villes.forEach(v => INDEX.set(v, gouv)));

/** Le gouvernorat d'une ville (« La Marsa » -> « Tunis ») ; une ville inconnue garde son nom */
export function gouvernoratDe(ville: string | undefined | null): string {
  if (!ville?.trim()) return 'Autre';
  return INDEX.get(normaliser(ville)) ?? ville.trim();
}
