import { DestroyRef, Injectable, computed, inject, signal } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable, catchError, forkJoin, of, tap } from 'rxjs';
import { AuthService } from './auth.service';
import {
  CATEGORIES_META,
  CanalNotification,
  CategorieNotification,
  LivraisonNotificationDto,
  NotificationDto,
  NotificationStatsDto,
  PageResponse,
  PreferenceNotificationDto
} from './notification.model';

@Injectable({ providedIn: 'root' })
export class NotificationService {
  private http = inject(HttpClient);
  private auth = inject(AuthService);
  private destroyRef = inject(DestroyRef);

  private readonly baseUrl = '/api/notifications';

  readonly notifications = signal<NotificationDto[]>([]);
  readonly historique = signal<PageResponse<NotificationDto> | null>(null);
  readonly stats = signal<NotificationStatsDto>({
    destinataireId: '',
    total: 0,
    nonLues: 0,
    critiquesNonLues: 0
  });
  readonly chargement = signal(false);
  readonly fluxActif = signal(false);
  readonly derniereNotification = signal<NotificationDto | null>(null);

  readonly nonLues = computed(() => this.stats().nonLues);
  readonly critiquesNonLues = computed(() => this.stats().critiquesNonLues);

  private streamController: AbortController | null = null;
  private streamDestinataireId: string | null = null;
  private reconnectTimer: ReturnType<typeof setTimeout> | null = null;
  private toastTimer: ReturnType<typeof setTimeout> | null = null;
  private tentativesReconnexion = 0;

  constructor() {
    this.destroyRef.onDestroy(() => this.arreterFlux());
  }

  /**
   * Charge les dernières notifications et les compteurs non lus d'un utilisateur.
   */
  chargerTout(destinataireId: string): Observable<{ liste: NotificationDto[]; stats: NotificationStatsDto }> {
    this.chargement.set(true);
    return forkJoin({
      liste: this.chargerPourDestinataire(destinataireId).pipe(catchError(() => of([] as NotificationDto[]))),
      stats: this.chargerCompteur(destinataireId).pipe(
        catchError(() =>
          of<NotificationStatsDto>({ destinataireId, total: 0, nonLues: 0, critiquesNonLues: 0 })
        )
      )
    }).pipe(
      tap(() => this.chargement.set(false))
    );
  }

  chargerPourDestinataire(
    destinataireId: string,
    options?: { nonLuesSeulement?: boolean; categorie?: CategorieNotification | null }
  ): Observable<NotificationDto[]> {
    let params = new HttpParams();
    if (options?.nonLuesSeulement) {
      params = params.set('nonLuesSeulement', 'true');
    }
    if (options?.categorie) {
      params = params.set('categorie', options.categorie);
    }
    return this.http
      .get<NotificationDto[]>(`${this.baseUrl}/destinataire/${encodeURIComponent(destinataireId)}`, { params })
      .pipe(tap(liste => this.notifications.set(liste)));
  }

  chargerHistorique(
    destinataireId: string,
    options?: { page?: number; size?: number; nonLuesSeulement?: boolean; categorie?: CategorieNotification | null }
  ): Observable<PageResponse<NotificationDto>> {
    let params = new HttpParams()
      .set('page', String(options?.page ?? 0))
      .set('size', String(options?.size ?? 15));
    if (options?.nonLuesSeulement) {
      params = params.set('nonLuesSeulement', 'true');
    }
    if (options?.categorie) {
      params = params.set('categorie', options.categorie);
    }
    this.chargement.set(true);
    return this.http
      .get<PageResponse<NotificationDto>>(
        `${this.baseUrl}/destinataire/${encodeURIComponent(destinataireId)}/historique`,
        { params }
      )
      .pipe(
        tap({
          next: page => {
            this.historique.set(page);
            this.chargement.set(false);
          },
          error: () => this.chargement.set(false)
        })
      );
  }

  chargerCompteur(destinataireId: string): Observable<NotificationStatsDto> {
    return this.http
      .get<NotificationStatsDto>(`${this.baseUrl}/destinataire/${encodeURIComponent(destinataireId)}/compteur`)
      .pipe(tap(s => this.stats.set(s)));
  }

  chargerLivraisons(notificationId: number): Observable<LivraisonNotificationDto[]> {
    return this.http.get<LivraisonNotificationDto[]>(`${this.baseUrl}/${notificationId}/livraisons`);
  }

  relancerLivraison(notificationId: number, canal: CanalNotification): Observable<LivraisonNotificationDto> {
    return this.http.post<LivraisonNotificationDto>(
      `${this.baseUrl}/${notificationId}/livraisons/${canal}/relancer`,
      {}
    );
  }

  chargerPreferences(): Observable<PreferenceNotificationDto[]> {
    return this.http.get<PreferenceNotificationDto[]>(`${this.baseUrl}/preferences/moi`);
  }

  enregistrerPreference(
    utilisateurId: string,
    payload: {
      typeEvenement: string;
      webActif: boolean;
      emailActif: boolean;
      whatsappActif: boolean;
      consentementWhatsapp: boolean;
    }
  ): Observable<PreferenceNotificationDto> {
    return this.http.put<PreferenceNotificationDto>(
      `${this.baseUrl}/preferences/${encodeURIComponent(utilisateurId)}`,
      payload
    );
  }

  marquerLue(id: number): Observable<NotificationDto> {
    return this.http.patch<NotificationDto>(`${this.baseUrl}/${id}/lue`, null).pipe(
      tap(maj => {
        const avant =
          this.notifications().find(n => n.id === id) ??
          this.historique()?.content.find(n => n.id === id);

        this.notifications.update(liste => liste.map(n => (n.id === id ? maj : n)));
        this.historique.update(p =>
          p ? { ...p, content: p.content.map(n => (n.id === id ? maj : n)) } : null
        );
        if (avant && !avant.lue && maj.lue) {
          this.stats.update(s => ({
            ...s,
            nonLues: Math.max(0, s.nonLues - 1),
            critiquesNonLues:
              maj.priorite === 'CRITIQUE' ? Math.max(0, s.critiquesNonLues - 1) : s.critiquesNonLues
          }));
        }
      })
    );
  }

  marquerToutesLues(destinataireId: string): Observable<{ marqueesLues: number }> {
    return this.http
      .patch<{ marqueesLues: number }>(
        `${this.baseUrl}/destinataire/${encodeURIComponent(destinataireId)}/toutes-lues`,
        null
      )
      .pipe(
        tap(() => {
          const maintenant = new Date().toISOString();
          this.notifications.update(liste =>
            liste.map(n => (n.lue ? n : { ...n, lue: true, dateLecture: maintenant }))
          );
          this.historique.update(p =>
            p
              ? {
                  ...p,
                  content: p.content.map(n => (n.lue ? n : { ...n, lue: true, dateLecture: maintenant }))
                }
              : null
          );
          this.stats.update(s => ({ ...s, nonLues: 0, critiquesNonLues: 0 }));
        })
      );
  }

  supprimer(id: number): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/${id}`).pipe(
      tap(() => {
        const cible =
          this.notifications().find(n => n.id === id) ??
          this.historique()?.content.find(n => n.id === id);

        this.notifications.update(liste => liste.filter(n => n.id !== id));
        this.historique.update(p =>
          p
            ? {
                ...p,
                content: p.content.filter(n => n.id !== id),
                totalElements: Math.max(0, p.totalElements - 1)
              }
            : null
        );
        if (cible) {
          this.stats.update(s => ({
            ...s,
            total: Math.max(0, s.total - 1),
            nonLues: !cible.lue ? Math.max(0, s.nonLues - 1) : s.nonLues,
            critiquesNonLues:
              !cible.lue && cible.priorite === 'CRITIQUE'
                ? Math.max(0, s.critiquesNonLues - 1)
                : s.critiquesNonLues
          }));
        }
      })
    );
  }

  /**
   * Vue globale d'audit plateforme (réservée au rôle ADMIN).
   */
  listerAdmin(filtres?: {
    destinataireId?: string;
    categorie?: CategorieNotification | '';
    typeEvenement?: string;
    lue?: '' | 'true' | 'false';
  }): Observable<NotificationDto[]> {
    let params = new HttpParams();
    if (filtres?.destinataireId?.trim()) {
      params = params.set('destinataireId', filtres.destinataireId.trim());
    }
    if (filtres?.categorie) {
      params = params.set('categorie', filtres.categorie);
    }
    if (filtres?.typeEvenement?.trim()) {
      params = params.set('typeEvenement', filtres.typeEvenement.trim());
    }
    if (filtres?.lue === 'true' || filtres?.lue === 'false') {
      params = params.set('lue', filtres.lue);
    }
    return this.http.get<NotificationDto[]>(this.baseUrl, { params });
  }

  /**
   * Démarre le flux SSE authentifié via fetch() pour recevoir en temps réel toutes les notifications
   * de l'utilisateur connecté (tous rôles : PATIENT, MEDECIN, LABORANTIN, PHARMACIEN, ADMIN).
   */
  demarrerFlux(destinataireId: string, onNotification?: (notif: NotificationDto) => void) {
    if (!destinataireId) return;
    if (this.streamDestinataireId === destinataireId && this.streamController) {
      return;
    }
    this.arreterFlux();
    this.streamDestinataireId = destinataireId;
    this.tentativesReconnexion = 0;
    this.ouvrirFlux(destinataireId, onNotification);
  }

  arreterFlux() {
    if (this.reconnectTimer) {
      clearTimeout(this.reconnectTimer);
      this.reconnectTimer = null;
    }
    this.streamController?.abort();
    this.streamController = null;
    this.streamDestinataireId = null;
    this.fluxActif.set(false);
  }

  reinitialiser() {
    this.arreterFlux();
    this.notifications.set([]);
    this.historique.set(null);
    this.stats.set({ destinataireId: '', total: 0, nonLues: 0, critiquesNonLues: 0 });
    this.derniereNotification.set(null);
  }

  fermerToast() {
    if (this.toastTimer) {
      clearTimeout(this.toastTimer);
      this.toastTimer = null;
    }
    this.derniereNotification.set(null);
  }

  routePourNotification(notif: NotificationDto): string {
    return CATEGORIES_META[notif.categorie]?.route ?? '/app/notifications';
  }

  private ouvrirFlux(destinataireId: string, onNotification?: (notif: NotificationDto) => void) {
    const controller = new AbortController();
    this.streamController = controller;

    const headers: Record<string, string> = { Accept: 'text/event-stream' };
    const token = this.auth.jeton() || this.auth.utilisateur()?.token;
    if (token) {
      headers['Authorization'] = `Bearer ${token}`;
    }
    const user = this.auth.utilisateur();
    if (user?.id) headers['X-User-Id'] = user.id;
    if (user?.role) headers['X-User-Role'] = user.role;

    void this.lireStream(destinataireId, headers, controller.signal, onNotification);
  }

  private async lireStream(
    destinataireId: string,
    headers: Record<string, string>,
    signal: AbortSignal,
    onNotification?: (notif: NotificationDto) => void
  ) {
    try {
      const response = await fetch(`${this.baseUrl}/stream/${encodeURIComponent(destinataireId)}`, {
        headers,
        signal
      });
      if (!response.ok || !response.body) {
        this.fluxActif.set(false);
        this.planifierReconnexion(destinataireId, signal, onNotification);
        return;
      }

      this.fluxActif.set(true);
      this.tentativesReconnexion = 0;

      const reader = response.body.getReader();
      const decoder = new TextDecoder();
      let buffer = '';

      while (!signal.aborted) {
        const { value, done } = await reader.read();
        if (done) break;
        buffer += decoder.decode(value, { stream: true });

        let index: number;
        while ((index = buffer.indexOf('\n\n')) !== -1) {
          const bloc = buffer.slice(0, index);
          buffer = buffer.slice(index + 2);
          this.traiterBlocSse(bloc, onNotification);
        }
      }
      this.fluxActif.set(false);
      this.planifierReconnexion(destinataireId, signal, onNotification);
    } catch {
      this.fluxActif.set(false);
      if (!signal.aborted) {
        this.planifierReconnexion(destinataireId, signal, onNotification);
      }
    }
  }

  private planifierReconnexion(
    destinataireId: string,
    signal: AbortSignal,
    onNotification?: (notif: NotificationDto) => void
  ) {
    if (signal.aborted || this.streamDestinataireId !== destinataireId) return;
    if (!this.auth.connecte()) return;
    const delais = [3000, 10000, 30000];
    const delai = delais[Math.min(this.tentativesReconnexion, delais.length - 1)];
    this.tentativesReconnexion++;
    this.reconnectTimer = setTimeout(() => {
      if (this.streamDestinataireId === destinataireId && this.auth.connecte()) {
        this.ouvrirFlux(destinataireId, onNotification);
      }
    }, delai);
  }

  private traiterBlocSse(bloc: string, onNotification?: (notif: NotificationDto) => void) {
    const lignes = bloc.split(/\r?\n/);
    let eventName = '';
    const dataLines: string[] = [];
    for (const ligne of lignes) {
      if (ligne.startsWith('event:')) eventName = ligne.slice(6).trim();
      else if (ligne.startsWith('data:')) dataLines.push(ligne.slice(5).trim());
    }
    if (eventName === 'connecte') {
      this.fluxActif.set(true);
      return;
    }
    if (eventName !== 'notification' || dataLines.length === 0) return;

    try {
      const notif = JSON.parse(dataLines.join('\n')) as NotificationDto;
      const dejaPresente = this.notifications().some(n => n.id === notif.id);
      this.notifications.update(liste => [notif, ...liste.filter(n => n.id !== notif.id)]);
      if (!dejaPresente) {
        this.stats.update(s => ({
          ...s,
          total: s.total + 1,
          nonLues: notif.lue ? s.nonLues : s.nonLues + 1,
          critiquesNonLues:
            !notif.lue && notif.priorite === 'CRITIQUE'
              ? s.critiquesNonLues + 1
              : s.critiquesNonLues
        }));
        this.historique.update(p =>
          p && p.number === 0
            ? {
                ...p,
                content: [notif, ...p.content.filter(n => n.id !== notif.id)].slice(0, p.size),
                totalElements: p.totalElements + 1
              }
            : p
        );
      }
      this.derniereNotification.set(notif);
      if (this.toastTimer) clearTimeout(this.toastTimer);
      this.toastTimer = setTimeout(() => this.derniereNotification.set(null), 7000);
      onNotification?.(notif);
    } catch {
      // Ignore payload illisible
    }
  }
}
