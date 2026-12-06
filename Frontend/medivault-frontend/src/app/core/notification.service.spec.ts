import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { NotificationService } from './notification.service';
import { AuthService } from './auth.service';
import { NotificationDto } from './notification.model';

function notifSample(overrides: Partial<NotificationDto> = {}): NotificationDto {
  return {
    id: 1,
    destinataireId: 'medecin-karim',
    destinataireRole: 'MEDECIN',
    categorie: 'ANALYSE',
    typeEvenement: 'ResultatDisponibleEvent',
    serviceSource: 'analyse-service',
    titre: 'Résultat disponible',
    message: 'Le bilan biologique du patient est disponible.',
    priorite: 'CRITIQUE',
    lue: false,
    dateCreation: '2026-12-04T20:00:00',
    dateLecture: null,
    referenceType: 'ANALYSE',
    referenceId: '42',
    eventId: 'evt-1',
    statutEmail: 'NON_CONFIGURE',
    ...overrides
  };
}

describe('NotificationService', () => {
  let service: NotificationService;
  let httpMock: HttpTestingController;
  let auth: AuthService;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()]
    });
    service = TestBed.inject(NotificationService);
    httpMock = TestBed.inject(HttpTestingController);
    auth = TestBed.inject(AuthService);
    service.reinitialiser();
  });

  afterEach(() => {
    service.arreterFlux();
    httpMock.verify();
  });

  it('devrait charger les notifications et les statistiques de compteur', () => {
    const sample = notifSample();
    service.chargerTout('medecin-karim').subscribe();

    const reqListe = httpMock.expectOne('/api/notifications/destinataire/medecin-karim');
    expect(reqListe.request.method).toBe('GET');
    reqListe.flush([sample]);

    const reqStats = httpMock.expectOne('/api/notifications/destinataire/medecin-karim/compteur');
    expect(reqStats.request.method).toBe('GET');
    reqStats.flush({ destinataireId: 'medecin-karim', total: 4, nonLues: 2, critiquesNonLues: 1 });

    expect(service.notifications().length).toBe(1);
    expect(service.nonLues()).toBe(2);
    expect(service.critiquesNonLues()).toBe(1);
  });

  it('devrait charger l historique pagine avec filtres et mettre a jour les compteurs lors de la lecture', () => {
    const sample = notifSample({ id: 10, lue: false, priorite: 'CRITIQUE' });
    service
      .chargerHistorique('labo-biolab', { page: 1, size: 12, nonLuesSeulement: true, categorie: 'ANALYSE' })
      .subscribe();

    const reqHist = httpMock.expectOne(
      r =>
        r.url === '/api/notifications/destinataire/labo-biolab/historique' &&
        r.params.get('page') === '1' &&
        r.params.get('size') === '12' &&
        r.params.get('nonLuesSeulement') === 'true' &&
        r.params.get('categorie') === 'ANALYSE'
    );
    reqHist.flush({
      content: [sample],
      totalElements: 13,
      totalPages: 2,
      number: 1,
      size: 12,
      first: false,
      last: true
    });

    service.stats.set({ destinataireId: 'labo-biolab', total: 13, nonLues: 3, critiquesNonLues: 1 });

    service.marquerLue(10).subscribe();
    const reqPatch = httpMock.expectOne('/api/notifications/10/lue');
    expect(reqPatch.request.method).toBe('PATCH');
    reqPatch.flush({ ...sample, lue: true, dateLecture: '2026-12-04T20:05:00' });

    expect(service.nonLues()).toBe(2);
    expect(service.critiquesNonLues()).toBe(0);
    expect(service.historique()?.content[0].lue).toBeTrue();
  });

  it('devrait marquer toutes les notifications lues et supprimer une notification', () => {
    const n1 = notifSample({ id: 1, lue: false, priorite: 'NORMALE' });
    service.notifications.set([n1]);
    service.stats.set({ destinataireId: 'pharmacie-centrale', total: 2, nonLues: 2, critiquesNonLues: 0 });

    service.marquerToutesLues('pharmacie-centrale').subscribe();
    const reqAll = httpMock.expectOne('/api/notifications/destinataire/pharmacie-centrale/toutes-lues');
    expect(reqAll.request.method).toBe('PATCH');
    reqAll.flush({ marqueesLues: 2 });

    expect(service.nonLues()).toBe(0);
    expect(service.notifications()[0].lue).toBeTrue();

    service.supprimer(1).subscribe();
    const reqDel = httpMock.expectOne('/api/notifications/1');
    expect(reqDel.request.method).toBe('DELETE');
    reqDel.flush(null);

    expect(service.notifications().length).toBe(0);
    expect(service.stats().total).toBe(1);
  });

  it('devrait interroger la vue admin et resoudre les routes par categorie', () => {
    service
      .listerAdmin({ destinataireId: 'patient-ahmed', categorie: 'ORDONNANCE', lue: 'false' })
      .subscribe();

    const reqAdmin = httpMock.expectOne(
      r =>
        r.url === '/api/notifications' &&
        r.params.get('destinataireId') === 'patient-ahmed' &&
        r.params.get('categorie') === 'ORDONNANCE' &&
        r.params.get('lue') === 'false'
    );
    expect(reqAdmin.request.method).toBe('GET');
    reqAdmin.flush([]);

    expect(service.routePourNotification(notifSample({ categorie: 'RENDEZVOUS' }))).toBe('/app/rendez-vous');
    expect(service.routePourNotification(notifSample({ categorie: 'ANALYSE' }))).toBe('/app/analyses');
    expect(service.routePourNotification(notifSample({ categorie: 'ORDONNANCE' }))).toBe('/app/ordonnances');
    expect(service.routePourNotification(notifSample({ categorie: 'SOIN_DOMICILE' }))).toBe('/app/soin-domicile');
    expect(service.routePourNotification(notifSample({ categorie: 'MEDICAMENT' }))).toBe('/app/medicaments');
    expect(service.routePourNotification(notifSample({ categorie: 'COMPTE' }))).toBe('/app/dashboard');
  });

  it('devrait recevoir et dedupliquer une notification SSE en temps reel', async () => {
    auth.connexion('ahmed.benali@medivault.tn');
    const liveNotif = notifSample({ id: 99, destinataireId: 'patient-ahmed', categorie: 'WAITLIST', priorite: 'HAUTE' });
    const encoder = new TextEncoder();
    const chunks = [
      encoder.encode('event: connecte\ndata: ok\n\n'),
      encoder.encode(`event: notification\ndata: ${JSON.stringify(liveNotif)}\n\n`)
    ];
    let idx = 0;
    const stream = new ReadableStream<Uint8Array>({
      pull(controller) {
        if (idx < chunks.length) {
          controller.enqueue(chunks[idx++]);
        } else {
          controller.close();
        }
      }
    });

    const originalFetch = window.fetch;
    spyOn(window, 'fetch').and.returnValue(
      Promise.resolve(new Response(stream, { status: 200, headers: { 'Content-Type': 'text/event-stream' } }))
    );

    const recues: NotificationDto[] = [];
    service.demarrerFlux('patient-ahmed', n => recues.push(n));

    await new Promise(resolve => setTimeout(resolve, 60));
    service.arreterFlux();
    window.fetch = originalFetch;

    expect(recues.length).toBe(1);
    expect(recues[0].id).toBe(99);
    expect(service.notifications().some(n => n.id === 99)).toBeTrue();
    expect(service.nonLues()).toBe(1);
    expect(service.derniereNotification()?.id).toBe(99);
  });
});
