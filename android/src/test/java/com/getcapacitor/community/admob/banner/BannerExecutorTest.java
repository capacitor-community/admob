package com.getcapacitor.community.admob.banner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.app.Activity;
import android.content.Context;
import android.content.res.Resources;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.RelativeLayout;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.core.graphics.Insets;
import androidx.core.view.WindowInsetsCompat;
import com.getcapacitor.JSObject;
import com.getcapacitor.PluginCall;
import com.getcapacitor.community.admob.helpers.AdViewIdHelper;
import com.getcapacitor.community.admob.helpers.RequestHelper;
import com.getcapacitor.community.admob.models.AdOptions;
import com.google.android.libraries.ads.mobile.sdk.banner.AdSize;
import com.google.android.libraries.ads.mobile.sdk.banner.AdView;
import com.google.android.libraries.ads.mobile.sdk.banner.BannerAd;
import com.google.android.libraries.ads.mobile.sdk.common.AdLoadCallback;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
@TestInstance(TestInstance.Lifecycle.PER_METHOD)
class BannerExecutorTest {

    final String LOG_TAG = "BannerExecutorTest Log Tag";

    @Mock(lenient = true)
    Context contextMock;

    @Mock(lenient = true)
    Activity activityMock;

    @Mock(lenient = true)
    Window windowMock;

    @Mock(lenient = true)
    WindowManager windowManagerMock;

    @Mock(lenient = true)
    Display displayMock;

    @Mock(lenient = true)
    WindowManager.LayoutParams attributesMock;

    @Mock
    BiConsumer<String, JSObject> notifierMock;

    @Mock
    ViewGroup viewGroupMock = mock(ViewGroup.class);

    MockedConstruction<AdView> adViewMockedConstruction;

    BannerExecutor sut;

    MockedStatic<AdSize> AdSizeStaticMock;

    @BeforeEach
    void beforeEach() {
        AdSizeStaticMock = Mockito.mockStatic(AdSize.class);
        reset(contextMock, activityMock, notifierMock, windowMock, windowManagerMock, displayMock, attributesMock);
        adViewMockedConstruction = Mockito.mockConstruction(AdView.class, (view, context) -> {
            BannerAd banner = mock(BannerAd.class);
            Mockito.lenient().when(view.getBannerAd()).thenReturn(banner);
            Mockito.lenient().when(banner.getAdSize()).thenReturn(AdSize.BANNER);
        });

        when(activityMock.getWindowManager()).thenReturn(windowManagerMock);
        when(activityMock.getWindow()).thenReturn(windowMock);

        when(windowMock.getDecorView()).thenReturn(viewGroupMock);

        when(windowManagerMock.getDefaultDisplay()).thenReturn(displayMock);
        when(windowMock.getAttributes()).thenReturn(attributesMock);

        when(activityMock.findViewById(anyInt())).thenReturn(viewGroupMock);
        when(viewGroupMock.getChildAt(anyInt())).thenReturn(viewGroupMock);

        sut = new BannerExecutor(() -> contextMock, () -> activityMock, notifierMock, LOG_TAG);
    }

    @AfterEach
    void afterEach() {
        adViewMockedConstruction.close();
        AdSizeStaticMock.close();
    }

    @Test
    @DisplayName("#awaitViewGroup gets the reference of the viewGroup where the banner ad will go")
    void awaitViewGroup() {
        sut.awaitViewGroup((found) -> {});
        verify(viewGroupMock).getChildAt(0);
    }

    @Nested
    @DisplayName("Show Banner")
    class ShowBanner {

        @Mock
        MockedStatic<android.util.Log> logMock;

        @Mock
        MockedConstruction<RelativeLayout> relativeLayoutMockedConstruction;

        @Mock
        MockedConstruction<CoordinatorLayout.LayoutParams> layoutParamsMockedConstruction;

        @Mock
        MockedStatic<AdOptions> adOptionsMockedStatic;

        @Mock
        MockedStatic<RequestHelper> requestHelperMockedStatic;

        @Mock
        MockedStatic<AdViewIdHelper> adViewIdHelperMockedStatic;

        @Mock
        AdOptions.AdOptionsFactory adOptionsFactoryMock;

        @Mock
        Resources resourcesMock;

        @Mock
        DisplayMetrics displayMetricsMock;

        ArgumentCaptor<Runnable> runnableArgumentCaptor;
        AdOptions adOptionsMockForTesting;

        @BeforeEach
        void beforeEach() {
            reset(adOptionsFactoryMock, resourcesMock, displayMetricsMock);
            runnableArgumentCaptor = ArgumentCaptor.forClass(Runnable.class);
            displayMetricsMock.density = 1f;

            adOptionsMockForTesting = new AdOptions.TesterAdOptionsBuilder().build();

            adOptionsMockedStatic.when(AdOptions::getFactory).thenReturn(adOptionsFactoryMock);
            Mockito.lenient().when(adOptionsFactoryMock.createBannerOptions(any())).thenReturn(adOptionsMockForTesting);

            when(contextMock.getResources()).thenReturn(resourcesMock);
            Mockito.lenient().when(resourcesMock.getDisplayMetrics()).thenReturn(displayMetricsMock);

            sut.awaitViewGroup((found) -> {});
        }

        @AfterEach
        void afterEach() {
            adOptionsMockedStatic.close();
            relativeLayoutMockedConstruction.close();
            layoutParamsMockedConstruction.close();
            requestHelperMockedStatic.close();
            adViewIdHelperMockedStatic.close();
        }

        private void useExistingLayoutParams() {
            CoordinatorLayout.LayoutParams params = layoutParamsMockedConstruction.constructed().get(0);
            when(relativeLayoutMockedConstruction.constructed().get(0).getLayoutParams()).thenReturn(params);
            clearInvocations(params);
        }

        @ParameterizedTest
        @CsvSource({ "0", "-1", "NaN", "Infinity", "2147483648" })
        void rejectsInvalidAdaptiveWidths(double width) {
            PluginCall call = mock(PluginCall.class);
            when(call.getDouble("width")).thenReturn(width);
            when(call.getData()).thenReturn(new JSObject().put("width", 1));
            sut.getAdaptiveBannerSize(call);
            verify(activityMock).runOnUiThread(runnableArgumentCaptor.capture());
            runnableArgumentCaptor.getValue().run();
            verify(call).reject("width must be a finite positive number of logical pixels");
            assertEquals(0, adViewMockedConstruction.constructed().size());
        }

        @ParameterizedTest
        @CsvSource({ "true, 300", "false, 400" })
        void calculatesAdaptiveSizeWithoutLoadingAnAd(boolean explicit, int width) {
            PluginCall call = mock(PluginCall.class);
            when(call.getData()).thenReturn(explicit ? new JSObject().put("width", width) : new JSObject());
            when(call.getDouble("width")).thenReturn(explicit ? (double) width : null);
            displayMetricsMock.density = 2;
            if (!explicit) when(viewGroupMock.getWidth()).thenReturn(800);
            AdSize size = mock(AdSize.class);
            when(size.getWidth()).thenReturn(width);
            when(size.getHeight()).thenReturn(50);
            AdSizeStaticMock.when(() -> AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(contextMock, width)).thenReturn(size);
            sut.getAdaptiveBannerSize(call);
            verify(activityMock).runOnUiThread(runnableArgumentCaptor.capture());
            try (MockedConstruction<android.graphics.Rect> rects = Mockito.mockConstruction(android.graphics.Rect.class)) {
                runnableArgumentCaptor.getValue().run();
            }
            verify(call).resolve(new BannerAdSizeInfo(width, 50));
            assertEquals(0, adViewMockedConstruction.constructed().size());
            verify(notifierMock, never()).accept(any(), any());
            requestHelperMockedStatic.verifyNoInteractions();
        }

        private void assertBannerSize(int width, int height) {
            clearInvocations(activityMock);
            PluginCall query = mock(PluginCall.class);
            sut.getBannerSize(query);
            verify(activityMock).runOnUiThread(runnableArgumentCaptor.capture());
            runnableArgumentCaptor.getValue().run();
            verify(query).resolve(new BannerAdSizeInfo(width, height));
        }

        @Test
        void returnsOnlyTheCurrentlyDisplayedSize() {
            assertBannerSize(0, 0);
            sut.showBanner(mock(PluginCall.class), true);
            verify(activityMock, atLeast(1)).runOnUiThread(runnableArgumentCaptor.capture());
            runnableArgumentCaptor.getValue().run();
            AdView ad = adViewMockedConstruction.constructed().get(0);
            AdSize size = mock(AdSize.class);
            when(size.getWidth()).thenReturn(320);
            when(size.getHeight()).thenReturn(50);
            when(ad.getBannerAd().getAdSize()).thenReturn(size);
            assertBannerSize(0, 0);
            ArgumentCaptor<AdLoadCallback<BannerAd>> listener = ArgumentCaptor.forClass((Class) AdLoadCallback.class);
            verify(ad).loadAd(any(), listener.capture());
            listener.getValue().onAdLoaded(mock(BannerAd.class));
            verify(activityMock, atLeast(1)).runOnUiThread(runnableArgumentCaptor.capture());
            runnableArgumentCaptor.getValue().run();
            assertBannerSize(320, 50);
            RelativeLayout layout = relativeLayoutMockedConstruction.constructed().get(0);
            when(layout.getVisibility()).thenReturn(View.GONE);
            assertBannerSize(0, 0);
            when(layout.getVisibility()).thenReturn(View.VISIBLE);
            assertBannerSize(320, 50);
            sut.removeBanner(mock(PluginCall.class));
            verify(activityMock, atLeast(1)).runOnUiThread(runnableArgumentCaptor.capture());
            runnableArgumentCaptor.getValue().run();
            assertBannerSize(0, 0);
            verify(ad).loadAd(any(), any());
        }

        private AdLoadCallback<BannerAd> prepare(PluginCall call) {
            when(adOptionsFactoryMock.createBannerOptions(any())).thenReturn(
                new AdOptions.TesterAdOptionsBuilder().setAdSize(BannerAdSizeEnum.BANNER).build()
            );
            sut.prepareBanner(call);
            verify(activityMock).runOnUiThread(runnableArgumentCaptor.capture());
            runnableArgumentCaptor.getValue().run();
            clearInvocations(activityMock);
            AdView ad = adViewMockedConstruction.constructed().get(adViewMockedConstruction.constructed().size() - 1);
            Mockito.lenient().when(ad.getBannerAd().getAdSize()).thenReturn(AdSize.BANNER);
            ArgumentCaptor<AdLoadCallback<BannerAd>> listener = ArgumentCaptor.forClass((Class) AdLoadCallback.class);
            verify(ad).loadAd(any(), listener.capture());
            return listener.getValue();
        }

        @Test
        void preparationDoesNotDisplayOrNotifySizeAndShowReusesLoadedView() {
            PluginCall call = mock(PluginCall.class);
            var listener = prepare(call);
            AdView ad = adViewMockedConstruction.constructed().get(0);
            verify(call, never()).resolve();
            listener.onAdLoaded(mock(BannerAd.class));
            verify(call).resolve();
            verify(notifierMock).accept(Mockito.eq(BannerAdPluginEvents.Loaded.getWebEventName()), any());
            verify(notifierMock, never()).accept(Mockito.eq(BannerAdPluginEvents.SizeChanged.getWebEventName()), any());
            verify(viewGroupMock, never()).addView(any());
            assertEquals(0, relativeLayoutMockedConstruction.constructed().size());
            sut.showBanner(mock(PluginCall.class), true);
            // SDK view getters require the UI thread; matching uses the prepared metadata.
            verify(activityMock).runOnUiThread(runnableArgumentCaptor.capture());
            runnableArgumentCaptor.getValue().run();
            assertEquals(1, adViewMockedConstruction.constructed().size());
            verify(ad).loadAd(any(), any());
            verify(viewGroupMock).addView(relativeLayoutMockedConstruction.constructed().get(0));
            verify(notifierMock).accept(BannerAdPluginEvents.SizeChanged.getWebEventName(), new BannerAdSizeInfo(320, 50));
            verify(notifierMock).accept(Mockito.eq(BannerAdPluginEvents.Loaded.getWebEventName()), any());
        }

        private AdView displayCurrentBanner() {
            sut.showBanner(mock(PluginCall.class), true);
            verify(activityMock).runOnUiThread(runnableArgumentCaptor.capture());
            runnableArgumentCaptor.getValue().run();
            AdView ad = adViewMockedConstruction.constructed().get(0);
            Mockito.lenient().when(ad.getBannerAd().getAdSize()).thenReturn(AdSize.BANNER);
            ArgumentCaptor<AdLoadCallback<BannerAd>> listener = ArgumentCaptor.forClass((Class) AdLoadCallback.class);
            verify(ad).loadAd(any(), listener.capture());
            listener.getValue().onAdLoaded(mock(BannerAd.class));
            verify(activityMock, atLeast(1)).runOnUiThread(runnableArgumentCaptor.capture());
            runnableArgumentCaptor.getValue().run();
            clearInvocations(activityMock, notifierMock);
            return ad;
        }

        @ParameterizedTest
        @CsvSource({ "true, 50, false", "false, 50, true", "true, 100, true" })
        void preparationKeepsCurrentBannerUntilShowReplacesIt(boolean visible, int height, boolean sizeChanged) {
            AdView current = displayCurrentBanner();
            RelativeLayout currentLayout = relativeLayoutMockedConstruction.constructed().get(0);
            when(currentLayout.getParent()).thenReturn(viewGroupMock);
            when(currentLayout.getVisibility()).thenReturn(visible ? View.VISIBLE : View.GONE);
            Mockito.lenient()
                .when(current.getBannerAd().getAdSize())
                .thenReturn(height == 100 ? AdSize.LARGE_BANNER : AdSize.BANNER);
            PluginCall call = mock(PluginCall.class);
            prepare(call).onAdLoaded(mock(BannerAd.class));
            verify(call).resolve();
            verify(current, never()).destroy();
            verify(currentLayout, never()).removeView(any());
            verify(notifierMock, never()).accept(Mockito.eq(BannerAdPluginEvents.SizeChanged.getWebEventName()), any());
            assertBannerSize(visible ? 320 : 0, visible ? height : 0);
            clearInvocations(activityMock);

            sut.showBanner(mock(PluginCall.class), true);
            verify(current, never()).destroy();
            verify(activityMock).runOnUiThread(runnableArgumentCaptor.capture());
            runnableArgumentCaptor.getValue().run();
            AdView prepared = adViewMockedConstruction.constructed().get(1);
            verify(current).destroy();
            verify(currentLayout).removeView(current);
            verify(viewGroupMock).removeView(currentLayout);
            verify(prepared).loadAd(any(), any());
            assertEquals(2, adViewMockedConstruction.constructed().size());
            verify(notifierMock).accept(Mockito.eq(BannerAdPluginEvents.Loaded.getWebEventName()), any());
            if (sizeChanged) {
                verify(notifierMock).accept(BannerAdPluginEvents.SizeChanged.getWebEventName(), new BannerAdSizeInfo(320, 50));
            } else {
                verify(notifierMock, never()).accept(Mockito.eq(BannerAdPluginEvents.SizeChanged.getWebEventName()), any());
            }
        }

        @ParameterizedTest
        @CsvSource({ "true", "false" })
        void preparationReplacementOrFailureLeavesCurrentBannerUnchanged(boolean replace) {
            AdView current = displayCurrentBanner();
            PluginCall first = mock(PluginCall.class);
            var oldListener = prepare(first);
            try (
                MockedStatic<android.os.Looper> looper = Mockito.mockStatic(android.os.Looper.class);
                MockedConstruction<android.os.Handler> handlers = Mockito.mockConstruction(android.os.Handler.class, (handler, context) ->
                    when(handler.post(any())).thenAnswer((invocation) -> {
                        invocation.<Runnable>getArgument(0).run();
                        return true;
                    })
                )
            ) {
                if (replace) {
                    PluginCall next = mock(PluginCall.class);
                    prepare(next).onAdLoaded(mock(BannerAd.class));
                    verify(next).resolve();
                } else {
                    com.google.android.libraries.ads.mobile.sdk.common.LoadAdError error = mock(
                        com.google.android.libraries.ads.mobile.sdk.common.LoadAdError.class
                    );
                    when(error.getMessage()).thenReturn("No fill");
                    when(error.getCode()).thenReturn(com.google.android.libraries.ads.mobile.sdk.common.LoadAdError.ErrorCode.NO_FILL);
                    oldListener.onAdFailedToLoad(error);
                }
                oldListener.onAdLoaded(mock(BannerAd.class));
                verify(first).reject(any(), Mockito.nullable(String.class));
                verify(first, never()).resolve();
                verify(adViewMockedConstruction.constructed().get(1)).destroy();
                verify(current, never()).destroy();
                verify(relativeLayoutMockedConstruction.constructed().get(0), never()).removeView(any());
                verify(notifierMock, never()).accept(Mockito.eq(BannerAdPluginEvents.SizeChanged.getWebEventName()), any());
                assertBannerSize(320, 50);
            }
        }

        @ParameterizedTest
        @CsvSource({ "true", "false" })
        void cancellationAndFailureDoNotChangeSizeOrAcceptLateCallbacks(boolean cancel) {
            PluginCall call = mock(PluginCall.class);
            var listener = prepare(call);
            try (
                MockedStatic<android.os.Looper> looper = Mockito.mockStatic(android.os.Looper.class);
                MockedConstruction<android.os.Handler> handlers = Mockito.mockConstruction(android.os.Handler.class)
            ) {
                if (cancel) {
                    sut.removeBanner(mock(PluginCall.class));
                } else {
                    com.google.android.libraries.ads.mobile.sdk.common.LoadAdError error = mock(
                        com.google.android.libraries.ads.mobile.sdk.common.LoadAdError.class
                    );
                    when(error.getMessage()).thenReturn("No fill");
                    when(error.getCode()).thenReturn(com.google.android.libraries.ads.mobile.sdk.common.LoadAdError.ErrorCode.NO_FILL);
                    listener.onAdFailedToLoad(error);
                }
                listener.onAdLoaded(mock(BannerAd.class));
                verify(call).reject(any(), Mockito.nullable(String.class));
                verify(call, never()).resolve();
                verify(notifierMock, never()).accept(Mockito.eq(BannerAdPluginEvents.SizeChanged.getWebEventName()), any());
                verify(notifierMock, never()).accept(Mockito.eq(BannerAdPluginEvents.Loaded.getWebEventName()), any());
            }
        }

        @ParameterizedTest
        @CsvSource({ "true, false", "false, false", "true, true", "false, true" })
        void showFallsBackToNormalLoadingForPendingOrMismatchedPreparation(boolean pending, boolean active) {
            if (active) {
                displayCurrentBanner();
                useExistingLayoutParams();
            }
            PluginCall prepared = mock(PluginCall.class);
            var listener = prepare(prepared);
            if (!pending) {
                listener.onAdLoaded(mock(BannerAd.class));
                when(adOptionsFactoryMock.createBannerOptions(any())).thenReturn(
                    new AdOptions.TesterAdOptionsBuilder().setAdSize(BannerAdSizeEnum.BANNER).setNpa(true).build()
                );
            }
            try (
                MockedStatic<android.os.Looper> looper = Mockito.mockStatic(android.os.Looper.class);
                MockedConstruction<android.os.Handler> handlers = Mockito.mockConstruction(android.os.Handler.class)
            ) {
                PluginCall show = mock(PluginCall.class);
                sut.showBanner(show, true);
                verify(activityMock).runOnUiThread(runnableArgumentCaptor.capture());
                runnableArgumentCaptor.getValue().run();
                verify(show).resolve();
                assertEquals(2, adViewMockedConstruction.constructed().size());
                verify(adViewMockedConstruction.constructed().get(active ? 0 : 1), times(active ? 2 : 1)).loadAd(any(), any());
                if (pending) verify(prepared).reject(any(), Mockito.<String>isNull());
            }
        }

        @ParameterizedTest
        @CsvSource({ "true", "false" })
        void legacyShowFollowedImmediatelyByHideOrRemoveStillWorks(boolean hide) {
            PluginCall show = mock(PluginCall.class);
            PluginCall action = mock(PluginCall.class);
            sut.showBanner(show, true);
            if (hide) sut.hideBanner(action);
            else sut.removeBanner(action);
            verify(activityMock, times(2)).runOnUiThread(runnableArgumentCaptor.capture());
            runnableArgumentCaptor.getAllValues().forEach(Runnable::run);
            verify(show).resolve();
            verify(action).resolve();
            AdView ad = adViewMockedConstruction.constructed().get(0);

            if (!hide) verify(ad).destroy();
        }

        @Test
        void preparationRegisteredAfterDestroyRejectsWithoutCreatingAView() {
            PluginCall call = mock(PluginCall.class);
            when(adOptionsFactoryMock.createBannerOptions(call)).thenAnswer((invocation) -> {
                when(activityMock.isDestroyed()).thenReturn(true);
                sut.destroy();
                return adOptionsMockForTesting;
            });
            sut.prepareBanner(call);
            verify(activityMock).runOnUiThread(runnableArgumentCaptor.capture());
            runnableArgumentCaptor.getValue().run();

            verify(call).reject("Activity unavailable");
            assertEquals(0, adViewMockedConstruction.constructed().size());
        }

        @Test
        void destroyDuringPreparedBannerSwapReleasesBothViewsOnce() throws Exception {
            AdView shown = displayCurrentBanner();
            prepare(mock(PluginCall.class)).onAdLoaded(mock(BannerAd.class));
            AdView replacement = adViewMockedConstruction.constructed().get(1);

            CountDownLatch destroyingShown = new CountDownLatch(1);
            CountDownLatch swapFinished = new CountDownLatch(1);
            Mockito.doAnswer((invocation) -> {
                destroyingShown.countDown();
                assertTrue(swapFinished.await(5, TimeUnit.SECONDS));
                return null;
            })
                .when(shown)
                .destroy();
            FutureTask<Void> teardown = new FutureTask<>(sut::destroy, null);
            // Start teardown after show has claimed the prepared view, and finish the swap
            // while the SDK is still destroying the displayed view on the other thread.
            adViewIdHelperMockedStatic
                .when(() -> AdViewIdHelper.getFinalAdId(any(), any(), any()))
                .thenAnswer((invocation) -> {
                    when(activityMock.isDestroyed()).thenReturn(true);
                    new Thread(teardown).start();
                    assertTrue(destroyingShown.await(5, TimeUnit.SECONDS));
                    return null;
                });
            try {
                sut.showBanner(mock(PluginCall.class), true);
            } finally {
                swapFinished.countDown();
            }
            teardown.get(5, TimeUnit.SECONDS);
            verify(activityMock).runOnUiThread(runnableArgumentCaptor.capture());
            runnableArgumentCaptor.getValue().run();

            verify(shown).destroy();
            verify(replacement).destroy();
        }

        @Test
        void destroyDestroysShownAndPreparedBanners() {
            AdView shown = displayCurrentBanner();
            PluginCall call = mock(PluginCall.class);
            prepare(call);
            try (
                MockedStatic<android.os.Looper> looper = Mockito.mockStatic(android.os.Looper.class);
                MockedConstruction<android.os.Handler> handlers = Mockito.mockConstruction(android.os.Handler.class, (handler, context) ->
                    when(handler.post(any())).thenAnswer((invocation) -> {
                        invocation.<Runnable>getArgument(0).run();
                        return true;
                    })
                )
            ) {
                sut.destroy();
            }
            verify(shown).destroy();
            verify(adViewMockedConstruction.constructed().get(1)).destroy();
            verify(call).reject(any(), Mockito.<String>isNull());
            assertBannerSize(0, 0);
        }

        @Test
        void callsThatArriveAroundDestroyAreRejected() {
            displayCurrentBanner();
            PluginCall hide = mock(PluginCall.class);
            sut.hideBanner(hide);
            verify(activityMock).runOnUiThread(runnableArgumentCaptor.capture());
            sut.destroy();
            runnableArgumentCaptor.getValue().run();
            verify(hide).reject("Banner was removed before it could be hidden");

            when(activityMock.isDestroyed()).thenReturn(true);
            PluginCall show = mock(PluginCall.class);
            sut.showBanner(show, true);
            verify(show).reject("Activity unavailable");
            assertEquals(1, adViewMockedConstruction.constructed().size());
        }

        @Test
        void showBannerDestroysItsBannerWhenTheActivityIsGoneBeforeLoading() {
            sut.showBanner(mock(PluginCall.class), true);
            verify(activityMock).runOnUiThread(runnableArgumentCaptor.capture());
            when(activityMock.isDestroyed()).thenReturn(true);
            runnableArgumentCaptor.getValue().run();
            AdView ad = adViewMockedConstruction.constructed().get(0);
            verify(ad, never()).loadAd(any(), any());
            verify(ad).destroy();
        }

        @Test
        @DisplayName("Banner constructs the request using the RequestHelper")
        void showBannerUsesRequestHelper() {
            PluginCall pluginCallMock = mock(PluginCall.class);

            sut.showBanner(pluginCallMock, true);
            verify(activityMock, atLeast(0)).runOnUiThread(any());
        }

        @Test
        @DisplayName("Updates the banner if more than one show request is done")
        void showBanner() {
            PluginCall pluginCallMock = mock(PluginCall.class);

            sut.showBanner(pluginCallMock, true);
            sut.showBanner(pluginCallMock, true);
            verify(activityMock, atLeast(0)).runOnUiThread(any());
        }

        @ParameterizedTest
        @CsvSource({ "BOTTOM_CENTER, 75, 0, 75", "TOP_CENTER, 120, 120, 0", "CENTER, 200, 0, 0" })
        void updatesExistingBannerLayoutAndSettlesCall(String position, int margin, int top, int bottom) {
            PluginCall initial = mock(PluginCall.class);
            PluginCall update = mock(PluginCall.class);
            sut.showBanner(initial, true);
            verify(activityMock).runOnUiThread(runnableArgumentCaptor.capture());
            runnableArgumentCaptor.getValue().run();
            clearInvocations(activityMock);
            useExistingLayoutParams();

            AdOptions options = new AdOptions.TesterAdOptionsBuilder().setPosition(position).setMargin(margin).build();
            when(adOptionsFactoryMock.createBannerOptions(any())).thenReturn(options);
            sut.showBanner(update, true);
            verify(activityMock).runOnUiThread(runnableArgumentCaptor.capture());
            runnableArgumentCaptor.getValue().run();

            assertEquals(1, adViewMockedConstruction.constructed().size());
            assertEquals(1, relativeLayoutMockedConstruction.constructed().size());
            CoordinatorLayout.LayoutParams params = layoutParamsMockedConstruction.constructed().get(0);
            verify(params).setMargins(0, top, 0, bottom);
            assertEquals(
                "TOP_CENTER".equals(position)
                    ? android.view.Gravity.TOP
                    : "CENTER".equals(position)
                      ? android.view.Gravity.CENTER_VERTICAL
                      : android.view.Gravity.BOTTOM,
                params.gravity & android.view.Gravity.VERTICAL_GRAVITY_MASK
            );
            verify(relativeLayoutMockedConstruction.constructed().get(0), times(2)).requestApplyInsets();
            verify(adViewMockedConstruction.constructed().get(0)).loadAd(any(), any());
            verify(update).resolve();

            RelativeLayout banner = relativeLayoutMockedConstruction.constructed().get(0);
            ArgumentCaptor<View.OnApplyWindowInsetsListener> listener = ArgumentCaptor.forClass(View.OnApplyWindowInsetsListener.class);
            verify(banner).setOnApplyWindowInsetsListener(listener.capture());
            WindowInsets platformInsets = mock(WindowInsets.class);
            WindowInsetsCompat compat = mock(WindowInsetsCompat.class);
            when(compat.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout())).thenReturn(
                Insets.of(0, 32, 0, 24)
            );
            try (MockedStatic<WindowInsetsCompat> conversion = Mockito.mockStatic(WindowInsetsCompat.class)) {
                conversion.when(() -> WindowInsetsCompat.toWindowInsetsCompat(platformInsets, banner)).thenReturn(compat);
                clearInvocations(params);
                listener.getValue().onApplyWindowInsets(banner, platformInsets);
                listener.getValue().onApplyWindowInsets(banner, platformInsets);
                verify(params, times(2)).setMargins(
                    0,
                    top + ("TOP_CENTER".equals(position) ? 32 : 0),
                    0,
                    bottom + ("TOP_CENTER".equals(position) ? 0 : 24)
                );
            }
        }

        @ParameterizedTest
        @CsvSource({ "ADAPTIVE_BANNER", "BANNER" })
        void centersUsingTheDisplayedSizeWhenUpdateSizeIsOmittedOrDifferent(BannerAdSizeEnum updateSize) {
            displayMetricsMock.widthPixels = 360;
            AdOptions initial = new AdOptions.TesterAdOptionsBuilder()
                .setAdSize(BannerAdSizeEnum.MEDIUM_RECTANGLE)
                .setPosition("BOTTOM_CENTER")
                .setMargin(0)
                .build();
            when(adOptionsFactoryMock.createBannerOptions(any())).thenReturn(initial);
            sut.showBanner(mock(PluginCall.class), true);
            verify(activityMock).runOnUiThread(runnableArgumentCaptor.capture());
            runnableArgumentCaptor.getValue().run();
            clearInvocations(activityMock);
            useExistingLayoutParams();
            AdView ad = adViewMockedConstruction.constructed().get(0);
            AdOptions update = new AdOptions.TesterAdOptionsBuilder()
                .setAdSize(updateSize)
                .setPosition("BOTTOM_CENTER")
                .setMargin(75)
                .build();
            when(adOptionsFactoryMock.createBannerOptions(any())).thenReturn(update);
            PluginCall call = mock(PluginCall.class);
            sut.showBanner(call, true);
            verify(activityMock).runOnUiThread(runnableArgumentCaptor.capture());
            runnableArgumentCaptor.getValue().run();
            CoordinatorLayout.LayoutParams params = layoutParamsMockedConstruction.constructed().get(0);
            verify(params).setMargins(0, 0, 0, 75);
            assertEquals(android.view.Gravity.CENTER_HORIZONTAL, params.gravity & android.view.Gravity.HORIZONTAL_GRAVITY_MASK);

            verify(ad).loadAd(any(), any());
            verify(call).resolve();
        }

        @Test
        void reloadsWhenRequestOptionsChangeEvenAlongsideLayout() {
            sut.showBanner(mock(PluginCall.class), true);
            verify(activityMock).runOnUiThread(runnableArgumentCaptor.capture());
            runnableArgumentCaptor.getValue().run();
            clearInvocations(activityMock);
            useExistingLayoutParams();
            AdOptions update = new AdOptions.TesterAdOptionsBuilder().setNpa(true).setMargin(75).build();
            when(adOptionsFactoryMock.createBannerOptions(any())).thenReturn(update);
            PluginCall call = mock(PluginCall.class);
            sut.showBanner(call, true);
            verify(activityMock).runOnUiThread(runnableArgumentCaptor.capture());
            runnableArgumentCaptor.getValue().run();
            requestHelperMockedStatic.verify(() -> RequestHelper.createBannerRequest(Mockito.eq(update), any(), any()));
            verify(adViewMockedConstruction.constructed().get(0), times(2)).loadAd(any(), any());
            verify(call).resolve();
        }

        @ParameterizedTest
        @CsvSource({
            "BOTTOM_CENTER, false, true,  24,   0, 0, 31",
            "BOTTOM_CENTER, true,  true,  24, 300, 0, 7",
            "BOTTOM_CENTER, true,  true,  24,   0, 0, 31",
            "BOTTOM_CENTER, false, true,   0,   0, 0, 7",
            "BOTTOM_CENTER, true,  true,   0, 300, 0, 7",
            "BOTTOM_CENTER, false, false, 24,   0, 0, 31",
            "BOTTOM_CENTER, true,  false, 24, 300, 0, 31",
            "TOP_CENTER,    false, true,  24,   0, 39, 0",
            "TOP_CENTER,    true,  true,  24, 300, 39, 0"
        })
        void appliesOnlyRemainingSafeAreaInsets(
            String position,
            boolean keyboardVisible,
            boolean systemBarsHandlesInsets,
            int safeBottom,
            int imeBottom,
            int expectedTop,
            int expectedBottom
        ) {
            adOptionsMockForTesting = new AdOptions.TesterAdOptionsBuilder().setPosition(position).setMargin(7).build();
            when(adOptionsFactoryMock.createBannerOptions(any())).thenReturn(adOptionsMockForTesting);
            sut.showBanner(mock(PluginCall.class), systemBarsHandlesInsets);

            RelativeLayout banner = relativeLayoutMockedConstruction.constructed().get(0);
            CoordinatorLayout.LayoutParams params = layoutParamsMockedConstruction.constructed().get(0);
            ArgumentCaptor<View.OnApplyWindowInsetsListener> listener = ArgumentCaptor.forClass(View.OnApplyWindowInsetsListener.class);
            verify(banner).setOnApplyWindowInsetsListener(listener.capture());
            verify(viewGroupMock, never()).setOnApplyWindowInsetsListener(any());
            WindowInsets platformInsets = mock(WindowInsets.class);
            WindowInsetsCompat compat = mock(WindowInsetsCompat.class);
            when(compat.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout())).thenReturn(
                Insets.of(0, 32, 0, safeBottom)
            );
            when(compat.isVisible(WindowInsetsCompat.Type.ime())).thenReturn(keyboardVisible);
            if (keyboardVisible) {
                when(compat.getInsets(WindowInsetsCompat.Type.ime())).thenReturn(Insets.of(0, 0, 0, imeBottom));
            }
            try (MockedStatic<WindowInsetsCompat> conversion = Mockito.mockStatic(WindowInsetsCompat.class)) {
                conversion.when(() -> WindowInsetsCompat.toWindowInsetsCompat(platformInsets, banner)).thenReturn(compat);
                clearInvocations(params);
                assertSame(platformInsets, listener.getValue().onApplyWindowInsets(banner, platformInsets));
                verify(params).setMargins(0, expectedTop, 0, expectedBottom);
            }
        }

        @ParameterizedTest
        @CsvSource({ "TOP_CENTER, 300, 0", "BOTTOM_CENTER, 0, 300", "CENTER, 0, 0" })
        void largeOffsetOnlyConsumesSpaceAtTheAnchoredEdge(String position, int top, int bottom) {
            adOptionsMockForTesting = new AdOptions.TesterAdOptionsBuilder().setPosition(position).setMargin(300).build();
            when(adOptionsFactoryMock.createBannerOptions(any())).thenReturn(adOptionsMockForTesting);
            sut.showBanner(mock(PluginCall.class), true);
            CoordinatorLayout.LayoutParams params = layoutParamsMockedConstruction.constructed().get(0);
            verify(params).setMargins(0, top, 0, bottom);
        }

        @Test
        void restoresMarginsAfterKeyboardClosesWithoutAccumulatingInsets() {
            adOptionsMockForTesting = new AdOptions.TesterAdOptionsBuilder().setPosition("BOTTOM_CENTER").setMargin(7).build();
            when(adOptionsFactoryMock.createBannerOptions(any())).thenReturn(adOptionsMockForTesting);
            sut.showBanner(mock(PluginCall.class), true);
            RelativeLayout banner = relativeLayoutMockedConstruction.constructed().get(0);
            CoordinatorLayout.LayoutParams params = layoutParamsMockedConstruction.constructed().get(0);
            ArgumentCaptor<View.OnApplyWindowInsetsListener> listener = ArgumentCaptor.forClass(View.OnApplyWindowInsetsListener.class);
            verify(banner).setOnApplyWindowInsetsListener(listener.capture());
            WindowInsets platformInsets = mock(WindowInsets.class);
            WindowInsetsCompat compat = mock(WindowInsetsCompat.class);
            when(compat.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout())).thenReturn(
                Insets.of(0, 32, 0, 24)
            );
            when(compat.isVisible(WindowInsetsCompat.Type.ime())).thenReturn(false, true, false, false);
            when(compat.getInsets(WindowInsetsCompat.Type.ime())).thenReturn(Insets.of(0, 0, 0, 300));
            try (MockedStatic<WindowInsetsCompat> conversion = Mockito.mockStatic(WindowInsetsCompat.class)) {
                conversion.when(() -> WindowInsetsCompat.toWindowInsetsCompat(platformInsets, banner)).thenReturn(compat);
                clearInvocations(params);
                for (int i = 0; i < 4; i++) {
                    listener.getValue().onApplyWindowInsets(banner, platformInsets);
                }
                var order = inOrder(params);
                order.verify(params).setMargins(0, 0, 0, 31);
                order.verify(params).setMargins(0, 0, 0, 7);
                order.verify(params, times(2)).setMargins(0, 0, 0, 31);
            }
        }

        @Test
        void requestsInsetsAfterAttachingBanner() {
            sut.showBanner(mock(PluginCall.class), true);
            RelativeLayout banner = relativeLayoutMockedConstruction.constructed().get(0);
            verify(banner, never()).requestApplyInsets();
            verify(activityMock).runOnUiThread(runnableArgumentCaptor.capture());
            runnableArgumentCaptor.getValue().run();
            var order = inOrder(viewGroupMock, banner);
            order.verify(viewGroupMock).addView(banner);
            order.verify(banner).requestApplyInsets();
        }
    }

    @Nested
    @DisplayName("Hide Banner")
    class HideBanner {

        @Mock
        MockedConstruction<RelativeLayout> relativeLayoutMockedConstruction;

        @Mock
        MockedConstruction<CoordinatorLayout.LayoutParams> layoutParamsMockedConstruction;

        @Mock(lenient = true)
        MockedStatic<AdOptions> adOptionsMockedStatic;

        @Mock(lenient = true)
        MockedStatic<RequestHelper> requestHelperMockedStatic;

        @Mock(lenient = true)
        MockedStatic<AdViewIdHelper> adViewIdHelperMockedStatic;

        @Mock(lenient = true)
        AdOptions.AdOptionsFactory adOptionsFactoryMock;

        @Mock(lenient = true)
        Resources resourcesMock;

        @Mock(lenient = true)
        DisplayMetrics displayMetricsMock;

        ArgumentCaptor<Runnable> runnableArgumentCaptor;
        AdOptions adOptionsMockForTesting;

        @BeforeEach
        void beforeEach() {
            reset(adOptionsFactoryMock, resourcesMock, displayMetricsMock);
            runnableArgumentCaptor = ArgumentCaptor.forClass(Runnable.class);
            displayMetricsMock.density = 1f;

            adOptionsMockForTesting = new AdOptions.TesterAdOptionsBuilder().build();

            adOptionsMockedStatic.when(AdOptions::getFactory).thenReturn(adOptionsFactoryMock);
            when(adOptionsFactoryMock.createBannerOptions(any())).thenReturn(adOptionsMockForTesting);

            when(contextMock.getResources()).thenReturn(resourcesMock);
            when(resourcesMock.getDisplayMetrics()).thenReturn(displayMetricsMock);

            sut.awaitViewGroup((found) -> {});
        }

        @AfterEach
        void afterEach() {
            adOptionsMockedStatic.close();
            relativeLayoutMockedConstruction.close();
            layoutParamsMockedConstruction.close();
            requestHelperMockedStatic.close();
            adViewIdHelperMockedStatic.close();
        }

        @Test
        @DisplayName("Hides the banner if it exist")
        void hideBanner() {
            PluginCall pluginCallMock = mock(PluginCall.class);

            sut.showBanner(pluginCallMock, true);
            sut.hideBanner(pluginCallMock);

            verify(activityMock, atLeast(1)).runOnUiThread(runnableArgumentCaptor.capture());
            List<Runnable> uiThreadRunnableSecondCall = runnableArgumentCaptor.getAllValues();
            uiThreadRunnableSecondCall.forEach(Runnable::run);
        }

        @Test
        @DisplayName("If not banner exist, return an error")
        void hideBannerWithoutExistentBanner() {
            PluginCall pluginCallMock = mock(PluginCall.class);
            assertEquals(0, adViewMockedConstruction.constructed().size()); // Correct environment

            sut.hideBanner(pluginCallMock);

            verify(activityMock, times(0)).runOnUiThread(runnableArgumentCaptor.capture()); // No Ui Calls
            verify(pluginCallMock, times(1)).reject(any());
        }
    }
}
