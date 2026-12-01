import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { AdMob, BannerAdPluginEvents } from '@capacitor-community/admob';
import { Capacitor } from '@capacitor/core';
import {
  IonContent,
  IonHeader,
  IonIcon,
  IonItem,
  IonItemGroup,
  IonLabel,
  IonList,
  IonListHeader,
  IonTitle,
  IonToolbar,
  ViewDidEnter,
  ViewWillEnter,
  ViewWillLeave,
} from '@ionic/angular';
import { addIcons } from 'ionicons';
import { checkmarkCircle, notificationsCircleOutline, playOutline } from 'ionicons/icons';
import { Subject, defer, firstValueFrom, forkJoin, fromEvent, filter, take, takeUntil, tap, timeout } from 'rxjs';
import { bannerBottomOptions } from '../../shared/ad.options';
import { ValidationResultService } from '../../shared/validation-result.service';
import { ValidationTestItem } from '../../shared/validation-test-item';
import { ViewModelStore } from '../../shared/view-model-store';

const testItems: ValidationTestItem[] = [
  {
    type: 'method',
    name: 'trackingAuthorizationStatus',
    expect: ['authorized', 'denied', 'notDetermined', 'restricted'],
  },
  { type: 'method', name: 'showBanner' },
  { type: 'event', name: BannerAdPluginEvents.SizeChanged, expect: 1 },
  { type: 'event', name: BannerAdPluginEvents.Loaded },
  { type: 'method', name: 'hideBanner' },
  { type: 'event', name: BannerAdPluginEvents.SizeChanged, expect: 0 },
  { type: 'method', name: 'resumeBanner' },
  { type: 'event', name: BannerAdPluginEvents.SizeChanged, expect: 1 },
  { type: 'method', name: 'removeBanner' },
  Capacitor.getPlatform() === 'ios'
    ? { type: 'method', name: 'getBannerSize' }
    : { type: 'event', name: BannerAdPluginEvents.SizeChanged, expect: 0 },
  { type: 'method', name: 'showBannerFailed' },
  { type: 'event', name: BannerAdPluginEvents.FailedToLoad, expect: 'error' },
];

@Component({
  selector: 'app-banner-validation',
  templateUrl: 'banner-validation.html',
  styleUrl: 'banner-validation.scss',
  imports: [
    IonHeader,
    IonToolbar,
    IonTitle,
    IonContent,
    IonList,
    IonListHeader,
    IonLabel,
    IonItem,
    IonItemGroup,
    IonIcon,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class BannerValidation implements ViewDidEnter, ViewWillEnter, ViewWillLeave {
  readonly vm = new ViewModel(this);
  constructor() {
    addIcons({ playOutline, notificationsCircleOutline, checkmarkCircle });
  }

  ionViewWillEnter(): void {
    void this.vm.enter();
  }

  ionViewDidEnter(): Promise<void> {
    return this.vm.run();
  }

  ionViewWillLeave(): void {
    this.vm.leave();
  }
}

class ViewModel extends ViewModelStore<BannerValidation> {
  readonly eventItems = signal<ValidationTestItem[]>([]);
  #visit?: AbortController;
  #ready?: Promise<void>;
  readonly #results = inject(ValidationResultService);
  #events = new Subject<{ name: BannerAdPluginEvents; value?: unknown }>();
  #ownsBanner = false;

  enter(): Promise<void> {
    this.leave();
    const visit = new AbortController();
    this.#visit = visit;
    const events = (this.#events = new Subject());
    this.eventItems.set(structuredClone(testItems));

    this.#ready = Promise.all(
      [
        AdMob.addListener(BannerAdPluginEvents.SizeChanged, (size) =>
          events.next({ value: size, name: BannerAdPluginEvents.SizeChanged }),
        ),
        AdMob.addListener(BannerAdPluginEvents.Loaded, () => events.next({ name: BannerAdPluginEvents.Loaded })),
        AdMob.addListener(BannerAdPluginEvents.FailedToLoad, (error) =>
          events.next({ value: error, name: BannerAdPluginEvents.FailedToLoad }),
        ),
      ].map(async (registration) => {
        const handle = await registration;
        if (visit.signal.aborted) await handle.remove();
        else visit.signal.addEventListener('abort', () => void handle.remove(), { once: true });
      }),
    ).then(() => undefined);
    return this.#ready;
  }

  async run(): Promise<void> {
    const signal = this.#visit?.signal;
    await this.#ready;
    if (!signal || signal.aborted) return;

    const operations: Record<string, () => Promise<unknown>> = {
      trackingAuthorizationStatus: async () => (await AdMob.trackingAuthorizationStatus()).status,
      showBanner: () => AdMob.showBanner(bannerBottomOptions),
      hideBanner: () => AdMob.hideBanner(),
      resumeBanner: () => AdMob.resumeBanner(),
      removeBanner: () => AdMob.removeBanner(),
      getBannerSize: async () => {
        const { width, height } = await AdMob.getBannerSize();
        if (width !== 0 || height !== 0) throw new Error('Removed banner still has a displayed size');
      },
      showBannerFailed: () => AdMob.showBanner({ adId: 'showBannerFailed' }),
    };
    for (const [methodRow, item] of testItems.entries()) {
      if (signal.aborted) return;
      if (item.type !== 'method') continue;
      const eventChecks = [];
      for (let row = methodRow + 1; testItems[row]?.type === 'event'; row++) {
        const expected = testItems[row];
        eventChecks.push(
          this.#events.pipe(
            filter((event) => {
              if (item.name === 'showBanner' && event.name === BannerAdPluginEvents.FailedToLoad)
                throw new Error('Banner failed to load');
              return event.name === expected.name && this.#results.resolveResult(expected, true, event.value) === true;
            }),
            take(1),
            tap(() => this.#mark(row, true)),
          ),
        );
      }
      if (item.name === 'showBanner') this.#ownsBanner = true;
      // Subscribe to every event before invoking the bridge. Native callbacks may arrive before its promise resolves.
      const passed = await firstValueFrom(
        forkJoin([
          ...eventChecks,
          defer(operations[item.name]).pipe(
            tap({
              next: (value) => this.#mark(methodRow, this.#results.resolveResult(item, true, value) === true),
              error: () => this.#mark(methodRow, false),
            }),
          ),
        ]).pipe(timeout(30_000), takeUntil(fromEvent(signal, 'abort'))),
      ).then(
        () => true,
        () => false,
      );
      if (!passed) {
        if (!signal.aborted && this.eventItems()[methodRow].result !== false) {
          for (let row = methodRow; row <= methodRow + eventChecks.length; row++) {
            if (this.eventItems()[row].result === undefined) this.#mark(row, false);
          }
        }
        return;
      }
      if (item.name === 'removeBanner') this.#ownsBanner = false;
    }
  }

  leave(): void {
    this.#visit?.abort();
    this.#events.complete();
    if (this.#ownsBanner) {
      this.#ownsBanner = false;
      void AdMob.removeBanner().catch(() => undefined);
    }
  }

  #mark(index: number, result: boolean): void {
    this.eventItems.update((items) => items.map((item, i) => (i === index ? { ...item, result } : item)));
  }
}
