import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { Sidebar } from './sidebar/sidebar';
import { Topbar } from './topbar/topbar';
import { LayoutService } from './layout.service';
import { AuthService } from '../core/auth.service';
import { SimulateurCrise } from '../features/medicaments/components/simulateur-crise';

// Cadre de l'espace connecté : menu latéral + en-tête + page du module (+ simulateur de crise pour l'administrateur)
@Component({
  selector: 'mv-shell',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterOutlet, Sidebar, Topbar, SimulateurCrise],
  templateUrl: './shell.html'
})
export class Shell {
  protected layout = inject(LayoutService);
  protected auth = inject(AuthService);
}
