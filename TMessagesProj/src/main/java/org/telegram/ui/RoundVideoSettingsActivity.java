package org.telegram.ui;

import android.content.Context;
import android.view.View;

import androidx.annotation.NonNull;

import com.radolyn.ayugram.AyuStrings;
import com.radolyn.ayugram.ExtraOption;
import com.radolyn.ayugram.LuxFragment;
import com.radolyn.ayugram.LuxPreview;
import com.radolyn.ayugram.LuxRow;
import com.radolyn.ayugram.LuxTiles;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.utils.recorder.round.RoundVideoFitter;
import org.telegram.utils.recorder.round.RoundVideoProbe;
import org.telegram.utils.recorder.round.RoundVideoSession;
import org.telegram.utils.settings.SharedSettings;

import java.util.ArrayList;
import java.util.Locale;

/** Configures round-video recording. */
public class RoundVideoSettingsActivity extends LuxFragment {

    private static final int ROW_STABILIZATION = 1;
    private static final int ROW_REAR = 2;
    private static final int ROW_INFO = 3;
    private static final int ROW_EXPOSURE = 5;
    private static final int ROW_ZOOM = 6;
    private static final int ROW_SMOOTH_ZOOM = 7;
    private static final int ROW_TWO_CAMERAS = 8;
    /** LuxGram: only while there are test clips, see RoundVideoProbe. */
    private static final int ROW_PROBE = 4;

    /** 0 is the bitrate of the phone's own camera. */
    private static final int[] BITRATES = {0, 20_000_000, 12_000_000, 8_000_000, 4_000_000, 2_000_000, 1_200_000, 750_000};

    private LuxPreview.Camera preview;
    private static final RoundVideoSession.OutputResolution[]
            CIRCLE_SIZES = {RoundVideoSession.OutputResolution.P2160, RoundVideoSession.OutputResolution.P1080, RoundVideoSession.OutputResolution.P640,
                    RoundVideoSession.OutputResolution.P480, RoundVideoSession.OutputResolution.P360},
            SQUARE_SIZES = {RoundVideoSession.OutputResolution.P2160, RoundVideoSession.OutputResolution.P1080, RoundVideoSession.OutputResolution.P720,
                    RoundVideoSession.OutputResolution.P480, RoundVideoSession.OutputResolution.P360};

    private LuxTiles shape, resolution, squareResolution, frames, bitrate, squareBitrate, camera;
    private String probeState = "";

    @Override
    protected CharSequence getTitle() {
        return t("Video messages", "Кружочки и квадраты");
    }

    @Override
    protected void createViews(Context context) {
        preview = own(new LuxPreview.Camera(context, getResourceProvider()));
        updatePreview();

        shape = own(new LuxTiles(context, getResourceProvider(), t("Shape", "Форма"), null, 2,
                () -> SharedSettings.roundVideoSquare.get() ? 1 : 0)
                .fill(new int[]{R.drawable.lux_shape_circle, R.drawable.lux_shape_square}, null,
                        new String[]{t("Circle", "Кружочек"), t("Square", "Квадрат")}, null, answer -> {
                            SharedSettings.roundVideoSquare.set(answer == 1);
                            changed();
                        }));

        resolution = own(sizes(context, false,
                t("The larger the number, the more details. 640p is recommended: Telegram doesn't show circles larger, so there is no point in more.",
                        "Чем больше число, тем больше деталей на видео. Рекомендуется 640p: крупнее Telegram кружочки не показывает, выше ставить смысла нет.")));
        squareResolution = own(sizes(context, true,
                t("A square is sent as it was recorded, so more really gives more details. 1080p is recommended: very clear, and the file is not too heavy yet. 720p is sent faster, 4K files are very large.",
                        "Квадрат уходит таким, каким снят, поэтому больше здесь правда значит чётче. Рекомендуется 1080p: очень чётко, и файл ещё не слишком тяжёлый. 720p отправляется быстрее, а в 4K файлы очень тяжёлые.")));

        frames = own(new LuxTiles(context, getResourceProvider(), t("Frames per second", "Кадров в секунду"),
                t("60 is smoother. If one of the cameras can't do it, the recording goes on at 30. In 4K LuxGram asks the camera for 60 too: the first time with each camera it checks for about a second whether the phone gives it, and if not, records at 30. 4K at 60 shows a narrower view and heats the phone more.",
                        "При 60 движение плавнее. Если одна из камер так не умеет, запись пойдёт в 30. В 4K LuxGram тоже просит у камеры 60: в первый раз с каждой камерой он около секунды проверяет, даёт ли их телефон, и если нет, снимает в 30. В 4K при 60 кадр немного уже, а телефон греется сильнее."), 2,
                () -> SharedSettings.roundVideoFrameRate.get() == RoundVideoSession.FrameRate.FPS_60 ? 1 : 0)
                .fill(null, new String[]{"30", "60"}, null, null, answer -> {
                    SharedSettings.roundVideoFrameRate.set(answer == 0 ? RoundVideoSession.FrameRate.FPS_30 : RoundVideoSession.FrameRate.FPS_60);
                    changed();
                }));

        bitrate = own(bitrates(context, false,
                t("How much data each second of the video gets: more is cleaner, but heavier. 4 Mbps is recommended: at 640p the eye sees no difference above it, and the video is sent faster.",
                        "Сколько данных достаётся каждой секунде видео: больше значит чище, но тяжелее. Рекомендуется 4 Мбит/с: на 640p выше разницы уже не видно, а отправка быстрее.")));
        squareBitrate = own(bitrates(context, true,
                t("12 Mbps is recommended for 1080p. For 720p 8 is enough, for 4K take “Max”, as much as the phone's own camera gives.",
                        "Для 1080p рекомендуется 12 Мбит/с. Для 720p хватит 8, для 4K бери «Макс.», это примерно столько же, сколько у родной камеры.")));

        camera = own(new LuxTiles(context, getResourceProvider(), t("Picture from the camera", "Картинка с камеры"),
                t("What the video is made from. “Best” takes the largest picture and the best processing, “Low” saves battery.",
                        "Из чего делается видео. «Лучшая» берёт самую большую картинку и лучшую обработку, «Низкая» бережёт батарею."), 4,
                () -> SharedSettings.roundVideoCameraResolution.get().ordinal())
                .fill(null, new String[]{"● ● ● ●", "● ● ●", "● ●", "●"},
                        new String[]{t("Best", "Лучшая"), t("High", "Высокая"), t("Medium", "Средняя"), t("Low", "Низкая")}, null, answer -> {
                            SharedSettings.roundVideoCameraResolution.set(RoundVideoSession.CameraResolution.values()[answer]);
                            changed();
                        }));
    }

    private LuxTiles sizes(Context context, boolean square, String about) {
        final RoundVideoSession.OutputResolution[] sizes = square ? SQUARE_SIZES : CIRCLE_SIZES;
        final int best = square ? 1 : 2; // 1080 or 640
        final String[] names = new String[sizes.length], labels = new String[sizes.length];
        for (int i = 0; i < sizes.length; i++) {
            names[i] = resolutionLabel(sizes[i]);
            labels[i] = i == best ? t("best", "лучшее") : " ";
        }
        return new LuxTiles(context, getResourceProvider(), t("Resolution", "Разрешение"), about, 5,
                () -> Math.max(0, java.util.Arrays.asList(sizes).indexOf(SharedSettings.getVideoResolution(square))))
                .best(best)
                .fill(null, names, labels, null, answer -> {
                    (square ? SharedSettings.squareVideoOutputResolution : SharedSettings.roundVideoOutputResolution).set(sizes[answer]);
                    changed();
                });
    }

    private LuxTiles bitrates(Context context, boolean square, String about) {
        final org.telegram.utils.settings.IntSetting setting = square ? SharedSettings.squareVideoBitrate : SharedSettings.roundVideoVideoBitrate;
        final int best = square ? 2 : 4; // 12 or 4 Mbps
        final String[] labels = new String[BITRATES.length];
        java.util.Arrays.fill(labels, t("Mbps", "Мбит/с"));
        labels[0] = t("like the camera", "как у камеры");
        labels[best] = t("best", "лучший");
        return new LuxTiles(context, getResourceProvider(), t("Bitrate", "Битрейт"), about, 4,
                () -> {
                    for (int i = 0; i < BITRATES.length; i++) {
                        if (BITRATES[i] == setting.get()) return i;
                    }
                    return 0;
                })
                .best(best)
                .fill(null, new String[]{t("Max", "Макс."), "20", "12", "8", "4", "2", "1.2", "0.75"}, labels, null, answer -> {
                    setting.set(BITRATES[answer]);
                    changed();
                });
    }

    private void updatePreview() {
        final boolean square = SharedSettings.roundVideoSquare.get();
        final RoundVideoSession.OutputResolution size = SharedSettings.getRecordedResolution(square, false);
        final int fps = SharedSettings.roundVideoFrameRate.get().getValue();
        preview.square = square;
        preview.info = SharedSettings.roundVideoInfo.get();
        preview.exposure = SharedSettings.roundVideoExposure.get();
        preview.zoom = SharedSettings.roundVideoZoom.get();
        preview.smoothZoom = SharedSettings.roundVideoSmoothZoom.get();
        preview.bitrate = bitrateLabel(SharedSettings.getVideoBitrate(square));
        final long weight = 7L * (SharedSettings.getVideoBitrate(square) + 100_000L) / 8;
        preview.weight = square ? weight : RoundVideoFitter.sentSize(weight);
        preview.steady = SharedSettings.roundVideoStabilization.get();
        preview.quality = resolutionLabel(size);
        preview.frames = fps + t(" FPS", " к/с");
        preview.result = square
                ? t("Sent as recorded: ", "Уйдёт как снято: ") + resolutionLabel(size) + ", " + bitrateLabel(SharedSettings.getVideoBitrate(true))
                : t("Sent as a circle, up to 640p", "Уйдёт кружочком, до 640p");
    }

    @Override
    protected void changed() {
        updatePreview();
        super.changed();
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        final boolean square = SharedSettings.roundVideoSquare.get();
        items.add(card(preview));
        gap(items);

        items.add(card(shape));
        items.add(UItem.asShadow(square
                ? AyuStrings.get(AyuStrings.ROUND_SQUARE_INFO) + "\n\n" + String.format(AyuStrings.get(AyuStrings.ROUND_SIZE),
                        AndroidUtilities.formatFileSize((SharedSettings.getVideoBitrate(true) + 192_000L) / 8L * 10L))
                : t("Telegram keeps a video message round only up to 640p, whatever the app. So with 1080p or 4K chosen a circle is recorded in 640p too, only secret chats get the larger size. It is sent while you record it and goes almost at once; the bitrate goes down by itself in a long one, because Telegram takes 12 MB at most. To send 1080p or 4K, choose the square before you record.",
                        "Telegram оставляет видео круглым, только если оно не больше 640p, в любом приложении. Поэтому, даже если выбрано 1080p или 4K, кружочек снимается в 640p; больше — только в секретных чатах. Он отправляется прямо во время съёмки и уходит почти сразу. В длинном битрейт сам снижается: Telegram принимает не больше 12 МБ. Чтобы отправить в 1080p или 4K, выбери квадрат до начала записи.")));

        header(items, "Quality of circles", "Качество кружочков");
        items.add(card(resolution));
        items.add(card(bitrate));
        gap(items);

        header(items, "Quality of squares", "Качество квадратов");
        items.add(card(squareResolution));
        items.add(card(squareBitrate));
        gap(items);

        header(items, "For both", "Для тех и других");
        items.add(card(frames));
        items.add(card(camera));
        gap(items);

        header(items, "Camera", "Камера");
        items.add(LuxRow.check(ROW_STABILIZATION, R.drawable.msg_photo_cropfix, AyuStrings.get(AyuStrings.ROUND_STABILIZATION),
                t("Removes the shaking of the hand. The rear camera uses the one built into the phone. For the front camera LuxGram steadies the picture by the gyroscope and crops the edges by 10%.",
                        "Убирает дрожание рук. На основной камере работает встроенная в телефон. На фронтальной LuxGram выравнивает картинку сам по гироскопу и обрезает края на 10 %."),
                SharedSettings.roundVideoStabilization.get()));
        items.add(LuxRow.check(ROW_INFO, R.drawable.msg_info, t("Recording details above the video", "Данные съёмки над видео"),
                t("Time, quality, frames, bitrate, size when sent and stabilization, as they really are at that moment. Only you see them, they are not in the video.",
                        "Секунда записи, качество, кадры, битрейт, вес при отправке и стабилизация, какие они на самом деле в эту секунду. Видишь только ты, на само видео они не попадают."),
                SharedSettings.roundVideoInfo.get()));
        items.add(LuxRow.check(ROW_EXPOSURE, R.drawable.msg_photo_settings, t("Exposure slider under the video", "Ползунок яркости под видео"),
                t("To the left the camera takes less light, so a lamp, a window or a screen is no longer a white spot. To the right a dark picture gets brighter. A tap on the number returns it to automatic.",
                        "Влево — камера берёт меньше света, и лампа, окно или экран перестают быть белым пятном. Вправо — тёмная картинка светлеет. Нажатие на число возвращает автоматику."),
                SharedSettings.roundVideoExposure.get()));
        items.add(LuxRow.check(ROW_ZOOM, R.drawable.msg_zoomin, t("Zoom slider under the video", "Ползунок зума под видео"),
                t("To the right the picture comes closer, to the left of 1× is the wide lens, if the camera has one. Two fingers on the video move the slider too, and the zoom stays when you let go. A tap on the number returns 1×.",
                        "Вправо — ближе, влево от 1× — широкий объектив, если он есть у камеры. Два пальца на видео тоже двигают ползунок, и зум остаётся, когда отпускаешь. Нажатие на число возвращает 1×."),
                SharedSettings.roundVideoZoom.get()));
        if (SharedSettings.roundVideoZoom.get()) {
            items.add(LuxRow.check(ROW_SMOOTH_ZOOM, R.drawable.msg_zoomin, t("Smooth zoom", "Плавный зум"),
                    t("The slider stands in the middle and sets the speed: the further to the right, the faster the picture comes closer, to the left it goes away. Let it go and it returns to the middle, the zoom stays.",
                            "Ползунок стоит посередине и задаёт скорость: чем дальше вправо, тем быстрее приближает, влево так же отдаляет. Отпустишь — вернётся в середину, а зум останется."),
                    SharedSettings.roundVideoSmoothZoom.get()));
        }
        if (RoundVideoSession.hasTwoCameras(getContext())) {
            items.add(LuxRow.check(ROW_TWO_CAMERAS, R.drawable.msg_photo_switch2, t("Both cameras at once", "Две камеры сразу"),
                    t("The front and the rear camera work together while you record, so the other one is there at once. It works at 30 frames per second: with 60 chosen one camera records, because with two the phone drops to 30. It gets warmer and uses more battery. Squares in 4K are recorded with one camera as before.",
                            "Передняя и задняя камеры работают вместе, пока идёт запись, и вторая включается мгновенно. Работает при 30 кадрах: если выбрано 60, снимает одна камера, иначе телефон сбросит кадры до 30. Телефон сильнее греется и тратит больше батареи. Квадраты в 4K снимаются одной камерой, как раньше."),
                    SharedSettings.roundVideoTwoCameras.get()));
        }
        items.add(LuxRow.check(ROW_REAR, ExtraOption.ROUND_REAR.icon, ExtraOption.ROUND_REAR.title(), ExtraOption.ROUND_REAR.info(), ExtraOption.ROUND_REAR.on));
        gap(items);

        if (!RoundVideoProbe.getClips().isEmpty()) {
            items.add(LuxRow.value(ROW_PROBE, R.drawable.msg_retry, AyuStrings.get(AyuStrings.ROUND_PROBE), null, probeState));
            gap(items);
        }
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        switch (item.id) {
            case ROW_STABILIZATION: SharedSettings.roundVideoStabilization.set(!SharedSettings.roundVideoStabilization.get()); break;
            case ROW_INFO: SharedSettings.roundVideoInfo.set(!SharedSettings.roundVideoInfo.get()); break;
            case ROW_EXPOSURE: SharedSettings.roundVideoExposure.set(!SharedSettings.roundVideoExposure.get()); break;
            case ROW_ZOOM: SharedSettings.roundVideoZoom.set(!SharedSettings.roundVideoZoom.get()); break;
            case ROW_SMOOTH_ZOOM: SharedSettings.roundVideoSmoothZoom.set(!SharedSettings.roundVideoSmoothZoom.get()); break;
            case ROW_TWO_CAMERAS:
                SharedSettings.roundVideoTwoCameras.set(!SharedSettings.roundVideoTwoCameras.get());
                RoundVideoSession.forgetTwoCameraFailures();
                break;
            case ROW_REAR: ExtraOption.ROUND_REAR.toggle(); break;
            case ROW_PROBE: askToProbe(); return;
            default: return;
        }
        changed();
    }

    private void askToProbe() {
        final java.util.List<java.io.File> clips = RoundVideoProbe.getClips();
        if (RoundVideoProbe.isRunning() || clips.isEmpty() || getParentActivity() == null) return;
        long size = 0;
        for (java.io.File clip : clips) size += clip.length();
        showDialog(new AlertDialog.Builder(getParentActivity())
                .setTitle(AyuStrings.get(AyuStrings.ROUND_PROBE))
                .setMessage(String.format(AyuStrings.get(AyuStrings.ROUND_PROBE_INFO), clips.size(), AndroidUtilities.formatFileSize(size)))
                .setPositiveButton(LocaleController.getString(R.string.OK), (dialog, which) -> startProbe())
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .create());
    }

    private void startProbe() {
        RoundVideoProbe.start(currentAccount, new RoundVideoProbe.Listener() {
            @Override
            public void onProgress(int done, int total) {
                probeState = done + " / " + total;
                listView.adapter.update(true);
            }

            @Override
            public void onFinished(@NonNull String report) {
                if (getParentActivity() == null) return;
                showDialog(new AlertDialog.Builder(getParentActivity())
                        .setTitle(AyuStrings.get(AyuStrings.ROUND_PROBE))
                        .setMessage(report)
                        .setPositiveButton(LocaleController.getString(R.string.OK), null)
                        .create());
            }
        });
    }

    private static String resolutionLabel(RoundVideoSession.OutputResolution resolution) {
        return resolution == RoundVideoSession.OutputResolution.P2160 ? "4K" : resolution.getSize() + "p";
    }

    private static String bitrateLabel(int bitrate) {
        final String number = bitrate % 1_000_000 == 0 ? String.valueOf(bitrate / 1_000_000) : String.format(Locale.US, "%.1f", bitrate / 1_000_000f);
        return number + t(" Mbps", " Мбит/с");
    }
}
