import { HttpInterceptorFn } from '@angular/common/http';

/** Adresse de la Gateway (point d'entrée unique de l'API), toujours sur le port 9000 du même PC */
export const URL_GATEWAY = `${location.protocol}//${location.hostname}:9000`;

// Tous les appels « /api/... » partent directement vers la Gateway (http://localhost:9000/api/...).
// Dans l'onglet Réseau du navigateur (Inspecter), chaque requête montre donc qu'elle passe par la Gateway ;
// la Gateway vérifie le jeton puis la relaie au bon microservice (trouvé dans Eureka).
// Placé APRÈS authInterceptor : celui-ci reconnaît encore les adresses « /api/... » pour y ajouter le jeton.
export const gatewayInterceptor: HttpInterceptorFn = (req, next) =>
  next(req.url.startsWith('/api/') ? req.clone({ url: URL_GATEWAY + req.url }) : req);
