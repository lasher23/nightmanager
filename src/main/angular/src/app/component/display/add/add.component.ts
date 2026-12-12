import {Component, EventEmitter, Input, OnInit, Output} from '@angular/core';

@Component({
    selector: 'app-add',
    templateUrl: './add.component.html',
    styleUrls: ['./add.component.css'],
    standalone: false
})
export class AddComponent implements OnInit {
  @Output()
  initialized = new EventEmitter<undefined>()
  @Input()
  addCount = 0;

  adds = [
    '/assets/adds/1386_2022.webp',
    '/assets/adds/ASW_Logo_weiss.webp',
    '/assets/adds/Bell_2022.webp',
    '/assets/adds/Bistro Restaurant Adler_2025.webp',
    '/assets/adds/Blesshess_2022.webp',
    '/assets/adds/Bodypower & Relax logo design _17.webp',
    '/assets/adds/Coiffure Flair_2022.webp',
    '/assets/adds/Die Mobiliar_2022.webp',
    '/assets/adds/Duss_Kuechen_Logo_RGB_300.webp',
    '/assets/adds/Elektro Widmer_2022.webp',
    '/assets/adds/EROWA_2023.webp',
    '/assets/adds/Estermann_Reisen_AG.webp',
    '/assets/adds/Fesartis_Logo.webp',
    '/assets/adds/Garage Helfenstein_2023.webp',
    '/assets/adds/Gebaeudetechnik Estermann_2022.webp',
    '/assets/adds/Iheimisch_Logo 40x30.webp',
    '/assets/adds/Jenny_Sience_2024.svg',
    '/assets/adds/La Pista_2025.webp',
    '/assets/adds/Limacher Treuhand_2022.webp',
    '/assets/adds/Logo_contrast_black.webp',
    '/assets/adds/LUKB_2022.webp',
    '/assets/adds/Metzgerei Loosli_2023.webp',
    '/assets/adds/Ofenbau_Burri_2025.webp',
    '/assets/adds/Ottos AG_2022.webp',
    '/assets/adds/Praxis fuer Homoeopathie_2025.webp',
    '/assets/adds/Raiffeisen_Logo_RGB_2026.svg',
    '/assets/adds/Roter Loewen_2023.webp',
    '/assets/adds/Schlosserei Daniel Estermann.webp',
    '/assets/adds/Schreinerei Schuler AG.svg',
    '/assets/adds/Schuerch Getraenke_2023.webp',
    '/assets/adds/Sportunion Hildisrieden.webp',
    '/assets/adds/Sumag_2025.webp',
    '/assets/adds/Therapie & Trainingscenter Hildisrieden_2022.webp',
    '/assets/adds/Tophinke_AG.webp',
    '/assets/adds/Tschopp Holzbau_2022.webp',
    '/assets/adds/Walther_Gebaudetechnik.webp',
    '/assets/adds/Werkstueck_2023.webp',
    '/assets/adds/Z-Holzbau Inserat.webp',
    '/assets/adds/Zwyssig Baeckerei_2022.webp',
  ];

  ngOnInit(): void {
    this.initialized.next(undefined);
  }
}
