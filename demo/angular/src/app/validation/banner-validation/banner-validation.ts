import { ChangeDetectionStrategy, Component, signal } from '@angular/core';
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
import { ValidationTestItem } from '../../shared/validation-test-item';
import { ViewModelStore } from '../../shared/view-model-store';

type BannerEvent =
  | { name: BannerAdPluginEvents.SizeChanged; width: number; height: number }
  | { name: BannerAdPluginEvents.Loaded }
  | { name: BannerAdPluginEvents.FailedToLoad; code: number; message: string };

interface ExpectedEvent {
  name: BannerAdPluginEvents;
  matches: (event: BannerEvent) => boolean;
}

function bannerSize(visible: boolean): ExpectedEvent {
  return {
    name: BannerAdPluginEvents.SizeChanged,
    matches: (event) =>
      event.name === BannerAdPluginEvents.SizeChanged &&
      (visible ? event.width > 0 && event.height > 0 : event.width === 0 && event.height === 0),
  };
}

const steps: { name: string; run: () => Promise<void>; events: ExpectedEvent[] }[] = [
  {
    name: 'trackingAuthorizationStatus',
    run: async () => {
      const { status } = await AdMob.trackingAuthorizationStatus();
      if (!['authorized', 'denied', 'notDetermined', 'restricted'].includes(status)) {
        throw new Error(`Unexpected tracking authorization status: ${status}`);
      }
    },
    events: [],
  },
  {
    name: 'showBanner',
    run: () => AdMob.showBanner(bannerBottomOptions),
    events: [
      bannerSize(true),
      { name: BannerAdPluginEvents.Loaded, matches: (event) => event.name === BannerAdPluginEvents.Loaded },
    ],
  },
  { name: 'hideBanner', run: () => AdMob.hideBanner(), events: [bannerSize(false)] },
  { name: 'resumeBanner', run: () => AdMob.resumeBanner(), events: [bannerSize(true)] },
  {
    name: 'removeBanner',
    run: () => AdMob.removeBanner(),
    events: Capacitor.getPlatform() === 'ios' ? [] : [bannerSize(false)],
  },
  ...(Capacitor.getPlatform() === 'ios'
    ? [
        {
          name: 'getBannerSize',
          run: async () => {
            const { width, height } = await AdMob.getBannerSize();
            if (width !== 0 || height !== 0) throw new Error('Removed banner still has a displayed size');
          },
          events: [],
        },
      ]
    : []),
  {
    name: 'showBannerFailed',
    run: () => AdMob.showBanner({ adId: 'showBannerFailed' }),
    events: [
      {
        name: BannerAdPluginEvents.FailedToLoad,
        matches: (event) =>
          event.name === BannerAdPluginEvents.FailedToLoad &&
          typeof event.code === 'number' &&
          typeof event.message === 'string',
      },
    ],
  },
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
  #events = new Subject<BannerEvent>();
  #ownsBanner = false;

  enter(): Promise<void> {
    this.leave();
    const visit = new AbortController();
    this.#visit = visit;
    const events = new Subject<BannerEvent>();
    this.#events = events;
    this.eventItems.set(
      steps.flatMap((step): ValidationTestItem[] => [
        { type: 'method', name: step.name },
        ...step.events.map(({ name }) => ({ type: 'event' as const, name })),
      ]),
    );

    this.#ready = Promise.all(
      [
        AdMob.addListener(BannerAdPluginEvents.SizeChanged, (size) =>
          events.next({ ...size, name: BannerAdPluginEvents.SizeChanged }),
        ),
        AdMob.addListener(BannerAdPluginEvents.Loaded, () => events.next({ name: BannerAdPluginEvents.Loaded })),
        AdMob.addListener(BannerAdPluginEvents.FailedToLoad, (error) =>
          events.next({ ...error, name: BannerAdPluginEvents.FailedToLoad }),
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

    let index = 0;
    for (const step of steps) {
      if (signal.aborted) return;
      const methodRow = index;
      const eventChecks = step.events.map((expected, offset) =>
        this.#events.pipe(
          filter((event) => {
            if (event.name === BannerAdPluginEvents.FailedToLoad && step.name === 'showBanner') {
              throw new Error(event.message);
            }
            return expected.matches(event);
          }),
          take(1),
          tap(() => this.#mark(methodRow + offset + 1, true)),
        ),
      );
      if (step.name === 'showBanner') this.#ownsBanner = true;
      // Subscribe to every event before invoking the bridge. Native callbacks may arrive before its promise resolves.
      const passed = await firstValueFrom(
        forkJoin([
          ...eventChecks,
          defer(step.run).pipe(
            tap({ next: () => this.#mark(methodRow, true), error: () => this.#mark(methodRow, false) }),
          ),
        ]).pipe(timeout(30_000), takeUntil(fromEvent(signal, 'abort'))),
      ).then(
        () => true,
        () => false,
      );
      if (!passed) {
        if (!signal.aborted && this.eventItems()[methodRow].result !== false) {
          for (let row = methodRow; row <= methodRow + step.events.length; row++) {
            if (this.eventItems()[row].result === undefined) this.#mark(row, false);
          }
        }
        return;
      }
      if (step.name === 'removeBanner') this.#ownsBanner = false;
      index += 1 + step.events.length;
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
