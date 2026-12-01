import { TestBed } from '@angular/core/testing';
import { AdMob, BannerAdPluginEvents, RewardAdPluginEvents } from '@capacitor-community/admob';
import { Mock, vi } from 'vitest';
import { BannerValidation } from './banner-validation/banner-validation';
import { RewardValidation } from './reward-validation/reward-validation';

const { addListener } = vi.hoisted(() => ({
  addListener: vi.fn<(event: string, listener: (value: unknown) => void) => Promise<{ remove: () => Promise<void> }>>(),
}));

vi.mock('@capacitor-community/admob', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@capacitor-community/admob')>()),
  AdMob: {
    addListener,
    trackingAuthorizationStatus: vi.fn(),
    showBanner: vi.fn(),
    hideBanner: vi.fn(),
    resumeBanner: vi.fn(),
    removeBanner: vi.fn(),
  },
}));

describe('Banner validation failure reporting', () => {
  let component: BannerValidation;
  let listeners: Map<string, (value?: unknown) => void>;
  const size = (width: number) => listeners.get(BannerAdPluginEvents.SizeChanged)!({ width, height: width });
  const loaded = () => listeners.get(BannerAdPluginEvents.Loaded)!();
  const emitFailure = (error: { code: number; message: string }) =>
    listeners.get(BannerAdPluginEvents.FailedToLoad)!(error);
  const validBanner = () => {
    loaded();
    size(50);
  };

  beforeEach(async () => {
    vi.useFakeTimers();
    vi.resetAllMocks();
    listeners = new Map();
    addListener.mockImplementation(async (event, listener) => {
      listeners.set(event, listener);
      return { remove: async () => undefined };
    });
    vi.mocked(AdMob.trackingAuthorizationStatus).mockResolvedValue({ status: 'authorized' });
    vi.mocked(AdMob.showBanner).mockImplementation(async ({ adId }) => {
      if (adId !== 'showBannerFailed') validBanner();
    });
    vi.mocked(AdMob.hideBanner).mockImplementation(async () => size(0));
    vi.mocked(AdMob.resumeBanner).mockImplementation(async () => size(50));
    vi.mocked(AdMob.removeBanner).mockImplementation(async () => size(0));
    component = TestBed.runInInjectionContext(() => new BannerValidation());
    await component.vm.enter();
  });

  afterEach(async () => {
    await component.vm.leave();
    vi.useRealTimers();
  });

  async function runValidation(): Promise<void> {
    const run = component.vm.run();
    await vi.runAllTimersAsync();
    await run;
  }

  function result(name: string): boolean | undefined {
    return component.vm.eventItems().find((item) => item.name === name)?.result;
  }

  it('passes an accepted invalid-ID request and its asynchronous failure event', async () => {
    vi.mocked(AdMob.showBanner).mockImplementation(async ({ adId }) => {
      if (adId === 'showBannerFailed') {
        setTimeout(() => emitFailure({ code: 1, message: 'Invalid ad unit ID' }), 0);
      } else validBanner();
    });

    await runValidation();

    expect(result('showBannerFailed')).toBe(true);
    expect(result(BannerAdPluginEvents.FailedToLoad)).toBe(true);
  });

  it('does not treat a rejected request as a successful request start', async () => {
    vi.mocked(AdMob.showBanner)
      .mockImplementationOnce(async () => validBanner())
      .mockRejectedValueOnce(new Error('Bridge unavailable'));

    await runValidation();

    expect(result('showBannerFailed')).toBe(false);
    expect(result(BannerAdPluginEvents.FailedToLoad)).toBeUndefined();
  });

  it('waits for a delayed load and the matching size even when size callbacks repeat', async () => {
    vi.mocked(AdMob.showBanner).mockImplementationOnce(async () => {
      size(0);
      setTimeout(() => {
        size(50);
        size(50);
      }, 2000);
      setTimeout(loaded, 8000);
    });
    const run = component.vm.run();
    await vi.advanceTimersByTimeAsync(7999);
    expect(AdMob.hideBanner).not.toHaveBeenCalled();
    await vi.runAllTimersAsync();
    await run;
    expect(AdMob.hideBanner).toHaveBeenCalledOnce();
    expect(
      component.vm
        .eventItems()
        .filter((item) => item.name === BannerAdPluginEvents.SizeChanged)
        .map((item) => item.result),
    ).toEqual([true, true, true, true]);
  });

  it('stops on a missing load, without attributing a later event to the next command', async () => {
    vi.mocked(AdMob.showBanner).mockImplementationOnce(async () => size(50));
    await runValidation();
    expect(result(BannerAdPluginEvents.Loaded)).toBe(false);
    expect(AdMob.hideBanner).not.toHaveBeenCalled();
  });

  it('cancels an unfinished visit and ignores callbacks retained by the old visit', async () => {
    vi.mocked(AdMob.showBanner).mockResolvedValueOnce();
    const previous = component.vm.run();
    await vi.advanceTimersByTimeAsync(100);
    const oldLoaded = listeners.get(BannerAdPluginEvents.Loaded)!;
    component.vm.leave();
    await component.vm.enter();
    oldLoaded();
    await previous;
    expect(AdMob.hideBanner).not.toHaveBeenCalled();
    expect(result(BannerAdPluginEvents.Loaded)).toBeUndefined();
  });

  it('does not pass the failure-event check merely because the request resolves', async () => {
    await runValidation();

    expect(result('showBannerFailed')).toBe(true);
    expect(result(BannerAdPluginEvents.FailedToLoad)).toBe(false);
  });
});

describe('Reward validation click reporting', () => {
  let component: RewardValidation;
  let listeners: Map<string, (value?: unknown) => void>;
  let removeClickListener: Mock<() => Promise<void>>;

  beforeEach(async () => {
    vi.useFakeTimers();
    vi.resetAllMocks();
    listeners = new Map();
    removeClickListener = vi.fn(async () => undefined);
    addListener.mockImplementation(async (event, listener) => {
      listeners.set(event, listener);
      return { remove: event === RewardAdPluginEvents.adClicked ? removeClickListener : async () => undefined };
    });
    component = TestBed.runInInjectionContext(() => new RewardValidation());
    await component.vm.enter();
  });

  afterEach(async () => {
    await component.vm.leave();
    await vi.runAllTimersAsync();
    vi.useRealTimers();
  });

  function result(name: string): boolean | undefined {
    return component.vm.eventItems().find((item) => item.name === name)?.result;
  }

  it.each([false, true])('records a click independently of reward completion (rewarded: %s)', (rewarded) => {
    expect(component.vm.eventItems().some((item) => item.name === RewardAdPluginEvents.adClicked)).toBe(true);
    if (rewarded) listeners.get(RewardAdPluginEvents.Rewarded)!({ type: 'coin', amount: 1 });
    expect(result(RewardAdPluginEvents.adClicked)).toBeUndefined();

    listeners.get(RewardAdPluginEvents.adClicked)!();

    expect(result(RewardAdPluginEvents.adClicked)).toBe(true);
    expect(result(RewardAdPluginEvents.Rewarded)).toBe(rewarded ? true : undefined);
    expect(result(RewardAdPluginEvents.Dismissed)).toBeUndefined();
  });

  it('removes the click listener when leaving the validation page', async () => {
    await component.vm.leave();
    expect(removeClickListener).toHaveBeenCalledTimes(1);
  });
});
