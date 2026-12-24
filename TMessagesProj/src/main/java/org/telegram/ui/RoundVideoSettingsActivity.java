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
    /** LuxGram: only while there are test clips, see RoundVideoProbe. */
    private static final int ROW_PROBE = 4;

    /** 0 is the bitrate of the phone's own camera. */
    private static final int[] BITRATES = {0, 20_000_000, 12_000_000, 8_000_000, 4_000_000, 2_000_000, 1_200_000, 750_000};

    private LuxPreview.Camera preview;
    private LuxTiles shape, resolution, frames, bitrate, camera;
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

        final RoundVideoSession.OutputResolution[] sizes = RoundVideoSession.OutputResolution.values();
        final String[] sizeNames = new String[sizes.length], sizeLabels = new String[sizes.length];
        for (int i = 0; i < sizes.length; i++) {
            sizeNames[i] = resolutionLabel(sizes[i]);
            sizeLabels[i] = sizes[i] == RoundVideoSession.OutputResolution.P640 ? t("best", "лучшее") : " ";
        }
        resolution = own(new LuxTiles(context, getResourceProvider(), t("Resolution", "Разрешение"),
                t("The larger the number, the more details. 640p is recommended for circles: Telegram doesn't show them larger, so there is no point in more. For squares more makes sense.",
                        "Чем больше число, тем больше деталей на видео. Для кружочков рекомендуется 640p: крупнее Telegram их не показывает, выше ставить смысла нет. Для квадратов больше имеет смысл."), 5,
                () -> SharedSettings.roundVideoOutputResolution.get().ordinal())
                .fill(null, sizeNames, sizeLabels, null, answer -> {
                    SharedSettings.roundVideoOutputResolution.set(sizes[answer]);
                    changed();
                }));

        frames = own(new LuxTiles(context, getResourceProvider(), t("Frames per second", "Кадров в секунду"),
                t("60 is smoother. If one of the cameras can't do it, the recording goes on at 30. 4K is always 30: phones don't give other apps more.",
                        "При 60 движение плавнее. Если одна из камер так не умеет, запись пойдёт в 30. В 4K всегда 30: больше телефон сторонним приложениям не даёт."), 2,
                () -> SharedSettings.roundVideoFrameRate.get() == RoundVideoSession.FrameRate.FPS_60 ? 1 : 0)
                .fill(null, new String[]{"30", "60"}, null, null, answer -> {
                    SharedSettings.roundVideoFrameRate.set(answer == 0 ? RoundVideoSession.FrameRate.FPS_30 : RoundVideoSession.FrameRate.FPS_60);
                    changed();
                }));

        final String mbps = t("Mbps", "Мбит/с");
        bitrate = own(new LuxTiles(context, getResourceProvider(), t("Bitrate", "Битрейт"),
                t("How much data each second of the video gets: more is cleaner, but heavier. 4 Mbps is recommended: at 640p the eye sees no difference above it, and the video is sent faster. For 1080p take 12, for 4K “Max”, as much as the phone's own camera gives.",
                        "Сколько данных достаётся каждой секунде видео: больше значит чище, но тяжелее. Рекомендуется 4 Мбит/с: на 640p выше разницы уже не видно, а отправка быстрее. Для 1080p бери 12, для 4K «Макс.», это столько же, сколько у родной камеры."), 4,
                () -> {
                    for (int i = 0; i < BITRATES.length; i++) {
                        if (BITRATES[i] == SharedSettings.roundVideoVideoBitrate.get()) return i;
                    }
                    return 0;
                })
                .fill(null, new String[]{t("Max", "Макс."), "20", "12", "8", "4", "2", "1.2", "0.75"},
                        new String[]{t("like the camera", "как у камеры"), mbps, mbps, mbps, t("best", "лучший"), mbps, mbps, mbps}, null, answer -> {
                            SharedSettings.roundVideoVideoBitrate.set(BITRATES[answer]);
                            changed();
                        }));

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

    private void updatePreview() {
        final boolean square = SharedSettings.roundVideoSquare.get();
        final RoundVideoSession.OutputResolution size = SharedSettings.roundVideoOutputResolution.get();
        final int fps = size == RoundVideoSession.OutputResolution.P2160 ? 30 : SharedSettings.roundVideoFrameRate.get().getValue();
        preview.square = square;
        preview.info = SharedSettings.roundVideoInfo.get();
        preview.exposure = SharedSettings.roundVideoExposure.get();
        preview.zoom = SharedSettings.roundVideoZoom.get();
        preview.bitrate = bitrateLabel(SharedSettings.getRoundVideoBitrate());
        final long weight = 7L * (SharedSettings.getRoundVideoBitrate() + 100_000L) / 8;
        preview.weight = square ? weight : RoundVideoFitter.sentSize(weight);
        preview.steady = SharedSettings.roundVideoStabilization.get();
        preview.quality = resolutionLabel(size);
        preview.frames = fps + t(" FPS", " к/с");
        preview.result = square
                ? t("Sent as recorded: ", "Уйдёт как снято: ") + resolutionLabel(size) + ", " + bitrateLabel(SharedSettings.getRoundVideoBitrate())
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
                        AndroidUtilities.formatFileSize((SharedSettings.getRoundVideoBitrate() + 192_000L) / 8L * 10L))
                : t("Telegram keeps a video message round only up to 640p, whatever the app. LuxGram records in the chosen quality and makes the picture smaller just before sending, with the highest bitrate Telegram takes. To send the recording untouched, choose the square.",
                        "Telegram оставляет видео круглым, только если оно не больше 640p, в любом приложении. LuxGram снимает в выбранном качестве и уменьшает картинку прямо перед отправкой, с самым высоким битрейтом, какой принимает Telegram. Чтобы запись ушла нетронутой, выбери квадрат.")));

        header(items, "Quality", "Качество");
        items.add(card(resolution));
        items.add(card(frames));
        items.add(card(bitrate));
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
