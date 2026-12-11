import {Component, OnInit} from '@angular/core';
import {Category} from '../../../model/Category';
import {CategoryService} from '../../../service/category.service';
import {SnackbarService} from '../../../service/snackbar.service';

@Component({
  selector: 'app-admin-categories',
  templateUrl: './admin-categories.component.html',
  standalone: false
})
export class AdminCategoriesComponent implements OnInit {
  categories: Category[] = [];
  savingIds = new Set<number>();

  constructor(
    private categoryService: CategoryService,
    private snackbarService: SnackbarService
  ) {
  }

  ngOnInit() {
    this.loadCategories();
  }

  private loadCategories() {
    this.categoryService.getAll().then(categories => {
      this.categories = categories.sort((a, b) => a.name.localeCompare(b.name));
    });
  }

  save(category: Category) {
    this.savingIds.add(category.id);
    this.categoryService.setShowOnDisplay(category)
      .then(() => this.snackbarService.showMessage('Anzeigeeinstellung gespeichert'))
      .catch(() => {
        category.showOnDisplay = !category.showOnDisplay;
        this.snackbarService.showMessage('Anzeigeeinstellung konnte nicht gespeichert werden');
      })
      .finally(() => this.savingIds.delete(category.id));
  }
}
