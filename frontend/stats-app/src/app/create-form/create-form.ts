import {Component, OnInit} from '@angular/core';
import {FormBuilder, FormGroup, ReactiveFormsModule, Validators} from '@angular/forms';
import {MatButton} from '@angular/material/button';
import {idExistsValidator} from '../validators/id-exists.validator';
import {StatService} from '../services/stat-service';
import {MatError, MatFormField, MatInput, MatLabel} from '@angular/material/input';
import {MatCheckbox} from '@angular/material/checkbox';
import {Stat} from '../models/stat';
import {Router} from '@angular/router';
import {MatOption} from '@angular/material/core';
import {MatSelect} from '@angular/material/select';
import {yAxisBoundsValidator} from '../validators/y-axis-bounds.validator';

@Component({
  selector: 'app-create-form',
  imports: [
    ReactiveFormsModule,
    MatButton,
    MatError,
    MatFormField,
    MatLabel,
    MatInput,
    MatCheckbox,
    MatOption,
    MatSelect
  ],
  templateUrl: './create-form.html',
  styleUrl: './create-form.css',
})
export class CreateForm implements OnInit {
  statForm!: FormGroup;
  submissionError: string = '';

  constructor(private readonly formBuilder: FormBuilder, private readonly statService: StatService, private readonly router: Router) {
  }

  ngOnInit(): void {
    this.statForm = this.formBuilder.group({
      id: ['', Validators.required, idExistsValidator(this.statService)],
      title: ['', Validators.required],
      chartType: ['line', Validators.required],
      effortComparison: [false],
      yAxisFormat: ['number', Validators.required],
      xAxisName: ['', Validators.required],
      yAxisName: ['', Validators.required],
      reverse: [false, Validators.required],
      stacked: [false],
      yAxisMin: [null],
      yAxisMax: [null],
      xAxisScaleType: ['time', Validators.required],
      xAxisUnit: ['']
    }, {updateOn: 'blur', validators: yAxisBoundsValidator});
  }

  onChartTypeChange(chartType: NonNullable<Stat['chartType']>): void {
    if (chartType !== 'bar') return;
    const control = this.statForm.get('stacked');
    if (control?.pristine) control.setValue(true);
  }

  protected onSubmit(): void {
    if (this.statForm.invalid) {
      return
    }

    const newStat: Stat = {
      id: this.statForm.value.id,
      title: this.statForm.value.title,
      chartType: this.statForm.value.chartType,
      effortComparison: this.statForm.value.effortComparison,
      yAxisFormat: this.statForm.value.yAxisFormat,
      xAxisName: this.statForm.value.xAxisName,
      yAxisName: this.statForm.value.yAxisName,
      reverse: this.statForm.value.reverse,
      stacked: this.statForm.value.stacked,
      yAxisMin: this.statForm.value.yAxisMin,
      yAxisMax: this.statForm.value.yAxisMax,
      xAxisScaleType: this.statForm.value.xAxisScaleType,
      xAxisUnit: this.statForm.value.xAxisUnit?.trim(),
      datasets: []
    }

    this.statService.addStat(newStat).subscribe({
      next: () => {
        this.router.navigate(['/stats', this.statForm.get('id')?.value])
          .catch(error => console.error('Could not navigate to the new chart.', error));
      },
      error: err => {
        console.error(err);
        this.submissionError = 'There was a problem saving your stat';
      }
    });
  }
}
