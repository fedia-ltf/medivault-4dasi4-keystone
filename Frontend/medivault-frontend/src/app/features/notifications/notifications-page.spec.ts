import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { registerLocaleData } from '@angular/common';
import localeFr from '@angular/common/locales/fr';
import { LOCALE_ID } from '@angular/core';
import { NotificationsPage } from './notifications-page';
import { AuthService } from '../../core/auth.service';
import { NotificationService } from '../../core/notification.service';

registerLocaleData(localeFr);

describe('NotificationsPage', () => {
  let httpMock: HttpTestingController;
  let auth: AuthService;
  let notifService: NotificationService;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [NotificationsPage],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: LOCALE_ID, useValue: 'fr-FR' }
      ]
    }).compileComponents();

    httpMock = TestBed.inject(HttpTestingController);
    auth = TestBed.inject(AuthService);
    notifService = TestBed.inject(NotificationService);
    notifService.reinitialiser();
  });

  afterEach(() => {
    notifService.reinitialiser();
    httpMock.verify();
  });

  function flushChargementInitial(destinataireId: string) {
    const reqHist = httpMock.expectOne(
      r => r.url === `/api/notifications/destinataire/${destinataireId}/historique`
    );
    reqHist.flush({
      content: [],
      totalElements: 0,
      totalPages: 0,
      number: 0,
      size: 12,
      first: true,
      last: true
    });
    const reqStats = httpMock.expectOne(`/api/notifications/destinataire/${destinataireId}/compteur`);
    reqStats.flush({ destinataireId, total: 0, nonLues: 0, critiquesNonLues: 0 });
  }

  it('devrait afficher les categories adaptees au LABORANTIN sans onglet admin', () => {
    auth.connexion('contact@biolab.tn');
    const fixture = TestBed.createComponent(NotificationsPage);
    fixture.detectChanges();
    flushChargementInitial('labo-biolab');
    fixture.detectChanges();

    const texte = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(texte).toContain('Analyses');
    expect(texte).not.toContain('Médicaments');
    expect(texte).not.toContain('Supervision globale plateforme');
  });

  it('devrait afficher les categories adaptees au PHARMACIEN', () => {
    auth.connexion('pharmacie.centrale@medivault.tn');
    const fixture = TestBed.createComponent(NotificationsPage);
    fixture.detectChanges();
    flushChargementInitial('pharmacie-centrale');
    fixture.detectChanges();

    const texte = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(texte).toContain('Médicaments');
    expect(texte).toContain('Ordonnances');
    expect(texte).toContain('Soin à domicile');
    expect(texte).not.toContain('Analyses');
  });

  it('devrait afficher l onglet supervision globale pour ADMIN et charger GET /api/notifications', () => {
    auth.connexion('admin@medivault.tn');
    const fixture = TestBed.createComponent(NotificationsPage);
    fixture.detectChanges();
    flushChargementInitial('admin');
    fixture.detectChanges();

    const texte = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(texte).toContain('Supervision globale plateforme (Admin)');

    const btnAdmin = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('button')).find(b =>
      b.textContent?.includes('Supervision globale plateforme')
    );
    expect(btnAdmin).toBeDefined();
    btnAdmin!.click();
    fixture.detectChanges();

    const reqAudit = httpMock.expectOne('/api/notifications');
    expect(reqAudit.request.method).toBe('GET');
    reqAudit.flush([]);
  });
});
