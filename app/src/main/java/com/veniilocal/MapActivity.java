package com.veniilocal;

import android.app.Activity;
import android.content.Intent;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.Gravity;
import android.view.MotionEvent;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/**
 * Experimental cartography viewer. Passive LOCAL robot-only LiDAR listening is
 * explicitly user-triggered; there are no movement commands, uploads or cloud.
 * Imported/observed bytes are raw greys, not inferred walls or real zones.
 */
public final class MapActivity extends Activity {
    private static final int BACKGROUND = Color.rgb(249, 251, 250);
    private static final int SURFACE = Color.WHITE;
    private static final int PALE = Color.rgb(239, 249, 245);
    private static final int LINE = Color.rgb(228, 238, 233);
    private static final int GREEN = Color.rgb(8, 191, 150);
    private static final int DARK_GREEN = Color.rgb(3, 116, 100);
    private static final int TEXT = Color.rgb(28, 51, 55);
    private static final int MUTED = Color.rgb(108, 134, 132);
    private static final int WARNING = Color.rgb(148, 96, 26);
    private static final int REQUEST_TXT = 407;
    private static final int REQUEST_MAP_JSON = 408;
    private static final int REQUEST_PNG = 409;
    private static final int MAX_IMPORT_BYTES = 6 * 1024 * 1024;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private volatile boolean destroyed;
    private TextView importResult, heading, metadata, statistics, modeLabel, cellLabel, zonesLabel, selectedZoneLabel;
    private LinearLayout zoneChoices;
    private int selectedZoneIndex = -1;
    private String gridIdentity;
    private java.util.List<MapZones.Zone> drawnZones = new java.util.ArrayList<>();
    private int selectedDrawn = -1, firstX = -1, firstY = -1;
    private boolean drawingZone;
    private Button drawZoneButton, deleteDrawnButton, clearZoneLibraryButton;
    private TextView drawnZoneStatus;
    private LinearLayout drawnZoneList;
    private Button importTxtButton, importMapButton;
    private Button captureShortButton, captureLongButton, copySummaryButton;
    private TextView captureStatus, trackingStatus, localPositionStatus, localMapSettings;
    private Button pollButton, stopPollButton;
    private PositionPlot positionPlot;
    private volatile boolean pollCancelled;
    private boolean polling;
    private volatile boolean capturing;
    private boolean analyzing, snapshotBusy;
    private Button saveSnapshotButton, loadSnapshotButton, deleteSnapshotButton;
    private TextView snapshotStatus;
    private android.widget.Spinner snapshotSelector;
    private int snapshotSlot = 0;
    private static final int MAP_SLOTS = 5;
    private static final int MAX_ZONE_SETS = 12;
    private String safeCaptureSummary;
    private Button rotateBtn, paletteBtn, zoomInBtn, zoomOutBtn, zoomFitBtn, exportBtn;
    private MapPreviewView mapView;
    private LinearLayout technicalPanel;
    private byte[] activeCells;
    private int activeWidth, activeHeight, turns, paletteMode;
    private double activeResolution = Double.NaN, activeXMin = Double.NaN, activeYMin = Double.NaN;


    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.WHITE);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BACKGROUND);
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(24));
        scroll.addView(root);
        setContentView(scroll);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        Button back = new Button(this);
        back.setText("‹");
        back.setAllCaps(false);
        back.setTextSize(28);
        back.setTextColor(DARK_GREEN);
        back.setBackground(shape(PALE, 15, LINE));
        back.setContentDescription("Retour à KOOMA-I");
        header.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        back.setOnClickListener(v -> finish());
        LinearLayout brand = new LinearLayout(this);
        brand.setOrientation(LinearLayout.VERTICAL);
        brand.setPadding(dp(14), 0, 0, 0);
        TextView title = label("Cartographie", 24, TEXT, true);
        brand.addView(title);
        brand.addView(label("KOOMA-I  •  Veniibot N1 Max", 12, MUTED, false));
        header.addView(brand, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(header);

        LinearLayout status = panel(root, 15);
        heading = label("AUCUNE CARTE RÉELLE", 16, DARK_GREEN, true);
        add(status, heading, 0);
        metadata = label("En attente de données • la carte réelle du N1 Max n'est pas validée.", 13, MUTED, false);
        add(status, metadata, 6);

        LinearLayout capturePanel = panel(root, 15);
        add(capturePanel, label("Écouter le LiDAR du N1 Max", 18, TEXT, true), 0);
        add(capturePanel, label("Connecte ton téléphone au Wi-Fi VENII. Pendant que le robot nettoie, lance une écoute passive : aucune commande de déplacement n'est envoyée.", 13, MUTED, false), 7);
        captureStatus = label("Aucune écoute réalisée depuis cette page.", 13, TEXT, false);
        add(capturePanel, captureStatus, 11);
        captureShortButton = button(capturePanel, "Écouter pendant 15 s");
        captureShortButton.setOnClickListener(v -> captureLidar(15));
        captureLongButton = button(capturePanel, "Écouter pendant 45 s (recommandé)");
        captureLongButton.setOnClickListener(v -> captureLidar(45));
        copySummaryButton = button(capturePanel, "Copier le rapport sans données privées");
        copySummaryButton.setEnabled(false);
        copySummaryButton.setAlpha(0.5f);
        copySummaryButton.setOnClickListener(v -> copySafeCaptureSummary());
        add(capturePanel, label("Le rapport copié contient uniquement des codes et statistiques, sans valeurs de coordonnées ni carte brute.", 12, MUTED, false), 7);

        LinearLayout trackingPanel = panel(root, 15);
        add(trackingPanel, label("Position et trajectoire", 18, TEXT, true), 0);
        add(trackingPanel, label("Suivi des signaux reçus pendant une écoute. Aucun parcours artificiel.", 12, MUTED, false), 6);
        trackingStatus = label("Aucune observation disponible. Lance une écoute LiDAR pour rechercher les rapports 1600 et 1599.", 13, TEXT, false);
        add(trackingPanel, trackingStatus, 8);
        add(trackingPanel, label("État de la collecte de carte", 16, TEXT, true), 10);
        localMapSettings = label("1707 et 889 : non observés. Lance une collecte pour lire les valeurs.", 13, MUTED, false);
        add(trackingPanel, localMapSettings, 6);
        pollButton = button(trackingPanel, "Collecte carte et positions (90 s max.)");
        pollButton.setOnClickListener(v -> captureLidar(45, true));
        stopPollButton = button(trackingPanel, "Arrêter le suivi");
        stopPollButton.setEnabled(false);
        stopPollButton.setOnClickListener(v -> {
            pollCancelled = true;
            stopPollButton.setEnabled(false);
            localPositionStatus.setText("Arrêt demandé • aucune nouvelle requête. Attente de la fin de lecture en cours.");
        });
        localPositionStatus = label("Les valeurs brutes seront affichées ici après le suivi. Ne partage pas une capture contenant des coordonnées privées.", 12, MUTED, false);
        add(trackingPanel, localPositionStatus, 8);
        positionPlot = new PositionPlot();
        positionPlot.setBackground(shape(PALE, 14, LINE));
        LinearLayout.LayoutParams plotParams = new LinearLayout.LayoutParams(-1, dp(220));
        plotParams.topMargin = dp(9);
        trackingPanel.addView(positionPlot, plotParams);
        add(trackingPanel, label("Nuage de points bruts, axes non calibrés. Aucun mur, aucun parcours continu et aucune direction physique déduits. Les points ne sont pas sauvegardés.", 12, MUTED, false), 6);

        LinearLayout mapCard = panel(root, 15);
        add(mapCard, label("Aperçu de la grille", 18, TEXT, true), 0);
        add(mapCard, label("La vue ne représente ni murs ni zones reconnues tant que le protocole n'est pas validé.", 12, MUTED, false), 6);

        mapView = new MapPreviewView();
        mapView.setBackground(shape(PALE, 18, LINE));
        LinearLayout.LayoutParams mapParams = new LinearLayout.LayoutParams(-1, dp(350));
        mapParams.topMargin = dp(12);
        mapCard.addView(mapView, mapParams);
        modeLabel = label("Aperçu en attente • zoom 1×", 12, MUTED, false);
        add(mapCard, modeLabel, 10);
        cellLabel = label("Touchez la grille après import pour lire les octets bruts.", 13, TEXT, false);
        add(mapCard, cellLabel, 6);

        add(mapCard, label("EXPLORER LA GRILLE", 11, DARK_GREEN, true), 14);
        LinearLayout firstRow = horizontal(mapCard);
        zoomOutBtn = smallButton(firstRow, "− Zoom");
        zoomFitBtn = smallButton(firstRow, "Cadrer");
        zoomInBtn = smallButton(firstRow, "+ Zoom");
        zoomOutBtn.setOnClickListener(v -> {
            mapView.setZoom(mapView.zoom - 0.5f); updateModeLabel();
        });
        zoomInBtn.setOnClickListener(v -> {
            mapView.setZoom(mapView.zoom + 0.5f); updateModeLabel();
        });
        zoomFitBtn.setOnClickListener(v -> {
            mapView.setZoom(1f); updateModeLabel();
        });

        LinearLayout secondRow = horizontal(mapCard);
        rotateBtn = smallButton(secondRow, "Rotation 90°");
        paletteBtn = smallButton(secondRow, "Couleurs");
        exportBtn = smallButton(secondRow, "Export PNG");
        rotateBtn.setOnClickListener(v -> {
            if (activeCells == null) return;
            turns = (turns + 1) % 4;
            renderActiveGrid();
        });
        paletteBtn.setOnClickListener(v -> {
            if (activeCells == null) return;
            paletteMode = (paletteMode + 1) % 3;
            renderActiveGrid();
        });
        exportBtn.setOnClickListener(v -> confirmExportPng());
        setToolsEnabled(false);

        add(mapCard, label("Pièces et zones manuelles", 17, TEXT, true), 14);
        add(mapCard, label("Rectangles sur la grille chargée, sans reconnaissance automatique ni commande au robot.", 12, MUTED, false), 5);
        drawnZoneStatus = label("Charge une grille pour définir des zones.", 13, TEXT, false);
        add(mapCard, drawnZoneStatus, 6);
        drawZoneButton = button(mapCard, "Définir une zone");
        drawZoneButton.setOnClickListener(v -> toggleZoneDrawing());
        deleteDrawnButton = button(mapCard, "Supprimer la zone sélectionnée");
        deleteDrawnButton.setOnClickListener(v -> deleteDrawnZone());
        drawnZoneList = new LinearLayout(this);
        drawnZoneList.setOrientation(LinearLayout.VERTICAL);
        add(mapCard, drawnZoneList, 6);
        refreshDrawnZones();
        // Put the grid before lengthy technical reports.
        root.removeView(mapCard);
        root.addView(mapCard, 2);

        LinearLayout savedPanel = panel(root, 15);
        add(savedPanel, label("Mes cartes sauvegardées", 18, TEXT, true), 0);
        add(savedPanel, label("Cinq emplacements privés. Choisis un emplacement avant d'enregistrer ou d'ouvrir une grille. Aucune synchronisation.", 12, MUTED, false), 6);
        snapshotSelector = new android.widget.Spinner(this);
        android.widget.ArrayAdapter<String> slots = new android.widget.ArrayAdapter<>(this,
            android.R.layout.simple_spinner_item,
            new String[]{"Carte 1 (ancienne sauvegarde)", "Carte 2", "Carte 3", "Carte 4", "Carte 5"});
        slots.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        snapshotSelector.setAdapter(slots);
        add(savedPanel, snapshotSelector, 8);
        snapshotSelector.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> p, View v, int position, long id) {
                if (!snapshotBusy) { snapshotSlot = position; refreshSnapshotButtons(); }
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> p) {}
        });
        snapshotStatus = label("Vérification de la sauvegarde locale…", 13, TEXT, false);
        add(savedPanel, snapshotStatus, 9);
        saveSnapshotButton = button(savedPanel, "Sauvegarder la grille affichée");
        saveSnapshotButton.setOnClickListener(v -> confirmSaveSnapshot());
        loadSnapshotButton = button(savedPanel, "Ouvrir la grille sauvegardée");
        loadSnapshotButton.setOnClickListener(v -> loadSnapshot());
        deleteSnapshotButton = button(savedPanel, "Supprimer la sauvegarde");
        deleteSnapshotButton.setOnClickListener(v -> confirmDeleteSnapshot());
        clearZoneLibraryButton = button(savedPanel, "Effacer toutes les annotations locales");
        clearZoneLibraryButton.setOnClickListener(v -> confirmClearZoneLibrary());
        migrateLegacyZones();
        refreshSnapshotButtons();

        LinearLayout importPanel = panel(root, 15);
        add(importPanel, label("Charger une carte", 18, TEXT, true), 0);
        add(importPanel, label("Import volontaire depuis le téléphone. Aucune carte n'est envoyée sur Internet.", 12, MUTED, false), 5);

        importMapButton = button(importPanel, "Importer un fichier JSON");
        importMapButton.setOnClickListener(v ->
            openDocument(REQUEST_MAP_JSON, new String[]{"application/json", "text/plain", "application/octet-stream"}));
        importTxtButton = button(importPanel, "Analyser un export LiDAR TXT");
        importTxtButton.setOnClickListener(v ->
            openDocument(REQUEST_TXT, new String[]{"text/plain"}));
        Button reset = button(importPanel, "Effacer l'aperçu");
        reset.setOnClickListener(v -> clearPreview());

        LinearLayout zoneCard = panel(root, 15);
        add(zoneCard, label("Étiquettes de zones (anciens brouillons)", 18, TEXT, true), 0);
        add(zoneCard, label("Les étiquettes sont des brouillons. Elles ne sont liées à aucune position ou région réelle.", 12, MUTED, false), 6);
        zonesLabel = label("Chargement des brouillons de zones…", 13, TEXT, false);
        add(zoneCard, zonesLabel, 10);
        zoneChoices = new LinearLayout(this);
        zoneChoices.setOrientation(LinearLayout.VERTICAL);
        add(zoneCard, zoneChoices, 8);
        selectedZoneLabel = label("Aucune étiquette sélectionnée. Aucun tracé spatial disponible.", 12, WARNING, false);
        add(zoneCard, selectedZoneLabel, 9);
        Button zones = button(zoneCard, "Gérer les zones dans KOOMA-I");
        zones.setOnClickListener(v -> {
            Intent intent = new Intent(this, KoomaHomeActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            intent.putExtra("open_tab", 0);
            startActivity(intent);
            finish();
        });
        add(zoneCard, label("Les rectangles manuels sont distincts de ces anciens brouillons. Le nettoyage par zone reste indisponible.", 12, WARNING, false), 7);
        refreshZones();

        LinearLayout reportCard = panel(root, 15);
        add(reportCard, label("Résultat de l'analyse", 17, TEXT, true), 0);
        importResult = label("Aucun fichier analysé. Lecture locale uniquement.", 13, TEXT, false);
        add(reportCard, importResult, 9);
        Button technical = button(reportCard, "Afficher les détails techniques");
        technicalPanel = new LinearLayout(this);
        technicalPanel.setOrientation(LinearLayout.VERTICAL);
        technicalPanel.setVisibility(View.GONE);
        add(reportCard, technicalPanel, 9);
        technical.setOnClickListener(v -> {
            boolean expand = technicalPanel.getVisibility() != View.VISIBLE;
            technicalPanel.setVisibility(expand ? View.VISIBLE : View.GONE);
            technical.setText(expand ? "Masquer les détails techniques" : "Afficher les détails techniques");
        });
        statistics = label("Statistiques : en attente d'une grille décodée.", 13, MUTED, false);
        add(technicalPanel, statistics, 4);
        add(technicalPanel, label("Format expérimental : width, height, map (Base64 / LZ4). Métadonnées facultatives : resolution, x_min et y_min.", 12, MUTED, false), 8);
        add(technicalPanel, label("Une vraie carte peut révéler le plan d'un domicile. Les exports PNG et TXT restent des actions volontaires.", 12, WARNING, false), 8);

        // Only an explicit diagnostic action can leave a one-shot map candidate in memory.
        String candidates = MapCandidateMemory.take();
        if (candidates != null) {
            importResult.setText("Analyse locale des données reçues pendant la dernière écoute LiDAR…");
            analyzeInBackground(candidates, REQUEST_TXT);
        }
    }

    /**
     * Listen only to the known local discovery/auth/status channel.
     * No movement code is sent and no raw map data leave this process.
     */
    private void captureLidar(int seconds) { captureLidar(seconds, false); }

    private void captureLidar(int seconds, boolean repeated) {
        if (capturing || analyzing || snapshotBusy || destroyed) return;
        capturing = true;
        polling = repeated;
        pollCancelled = false;
        positionPlot.setPoints(java.util.Collections.emptyList());
        localPositionStatus.setText(repeated ? "Lecture des coordonnées en cours…"
            : "Les coordonnées privées ne sont pas retenues pendant l'écoute passive.");
        safeCaptureSummary = null;
        localMapSettings.setText("Lecture des rapports 1707 et 889 en cours…");
        updateCaptureButtons();
        // Prevent a previously imported map being mistaken for the current live scan.
        setActiveGrid(null, 0, 0);
        heading.setText("ÉCOUTE LOCALE EN COURS");
        metadata.setText(repeated ? "Aucune carte encore reçue • lecture répétée de l'état."
            : "Aucune carte encore reçue • écoute de " + seconds + " secondes.");
        statistics.setText("Statistiques : en attente de données LiDAR.");
        captureStatus.setText(repeated ? "Écoute continue jusqu’à 90 s après connexion. Six lectures 888 maximum, sans ordre de mouvement."
            : "Écoute pendant " + seconds + " s… Le nettoyage, s'il est en cours, continue indépendamment.");
        importResult.setText("Analyse en attente de données du robot.");
        trackingStatus.setText("Écoute en cours • en attente des premiers messages du robot.");

        io.execute(() -> {
            VeniiClient.LidarReport report = null;
            String errorMessage = null;
            try {
                ConnectivityManager cm = (ConnectivityManager)getSystemService(Context.CONNECTIVITY_SERVICE);
                if (cm == null) throw new IllegalStateException("Gestionnaire Wi-Fi indisponible");
                Network robotNetwork = null;
                for (Network network : cm.getAllNetworks()) {
                    NetworkCapabilities caps = cm.getNetworkCapabilities(network);
                    if (caps == null || !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue;
                    if (robotNetwork == null) robotNetwork = network;
                    android.net.LinkProperties properties = cm.getLinkProperties(network);
                    if (properties == null) continue;
                    boolean matched = false;
                    for (android.net.LinkAddress address : properties.getLinkAddresses()) {
                        byte[] bytes = address.getAddress().getAddress();
                        if (bytes.length == 4 && (bytes[0] & 255) == 192 &&
                                (bytes[1] & 255) == 168 && (bytes[2] & 255) == 78) {
                            matched = true;
                            break;
                        }
                    }
                    if (matched) {
                        robotNetwork = network;
                        break;
                    }
                }
                if (robotNetwork == null)
                    throw new IllegalStateException("Aucun réseau Wi-Fi détecté. Connecte le téléphone au Wi-Fi VENII.");
                VeniiClient.LidarProgress progress = observation -> runOnUiThread(() -> {
                    if (!destroyed && capturing) trackingStatus.setText("OBSERVATION EN COURS\n" + observation);
                });
                report = repeated ? VeniiClient.pollPositions(robotNetwork, progress, () -> pollCancelled || destroyed)
                    : VeniiClient.listenForLidar(robotNetwork, seconds, progress);
            } catch (Exception failure) {
                errorMessage = "Écoute impossible : " + failure.getClass().getSimpleName()
                    + ". Vérifie le Wi-Fi VENII et réessaie depuis la page Cartographie.";
            }
            final VeniiClient.LidarReport result = report;
            final String failed = errorMessage;
            runOnUiThread(() -> {
                if (destroyed) return;
                capturing = false;
                polling = false;
                if (failed != null) {
                    if (repeated) localPositionStatus.setText("Aucune coordonnée : connexion impossible.");
                    captureStatus.setText(failed);
                    trackingStatus.setText("Aucune observation : connexion impossible.");
                    localMapSettings.setText("1707 et 889 : connexion impossible, aucune valeur reçue.");
                    heading.setText("AUCUNE CARTE REÇUE");
                    metadata.setText("Impossible d'observer le robot pendant cette tentative.");
                    importResult.setText("Aucun fichier ni carte reçu lors de cette tentative.");
                } else if (result != null) {
                    safeCaptureSummary = result.summary();
                    localMapSettings.setText(result.localMapSettings());
                    trackingStatus.setText("RÉSULTAT DE LA DERNIÈRE OBSERVATION\n" + result.trackingSummary());
                    if (repeated) {
                        localPositionStatus.setText(result.localPositionDetails()
                            + "\nUnités et signification à vérifier.");
                        positionPlot.setPoints(result.localPoints());
                    }
                    captureStatus.setText("Rapport d'écoute (données privées masquées) :\n"
                        + safeCaptureSummary);
                    if (result.hasPayload()) {
                        importResult.setText("Données candidates reçues : analyse locale du format en cours…");
                        analyzeInBackground(result.rawPayloads(), REQUEST_TXT);
                    } else {
                        heading.setText("AUCUNE GRILLE REÇUE");
                        metadata.setText("Aucun contenu candidat cartographique dans cette écoute.");
                        importResult.setText("Aucun bloc cartographique décodable reçu. "
                            + "Les signaux de position éventuels ne constituent pas une carte.");
                    }
                }
                updateCaptureButtons();
            });
        });
    }

    private void updateCaptureButtons() {
        boolean idle = !capturing && !analyzing && !snapshotBusy;
        if (captureShortButton != null) captureShortButton.setEnabled(idle);
        if (captureLongButton != null) captureLongButton.setEnabled(idle);
        if (pollButton != null) pollButton.setEnabled(idle);
        if (stopPollButton != null) stopPollButton.setEnabled(capturing && polling && !pollCancelled);
        if (importMapButton != null) importMapButton.setEnabled(idle);
        if (importTxtButton != null) importTxtButton.setEnabled(idle);
        refreshSnapshotButtons();
        refreshDrawnZones();
        if (copySummaryButton != null) {
            boolean available = !capturing && safeCaptureSummary != null;
            copySummaryButton.setEnabled(available);
            copySummaryButton.setAlpha(available ? 1f : 0.5f);
        }
    }

    private void copySafeCaptureSummary() {
        if (safeCaptureSummary == null) return;
        android.content.ClipboardManager clipboard =
            (android.content.ClipboardManager)getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) {
            android.widget.Toast.makeText(this, "Presse-papiers indisponible",
                android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText(
            "KOOMA-I • écoute LiDAR", "KOOMA-I • Rapport d'écoute LiDAR\n" + safeCaptureSummary));
        android.widget.Toast.makeText(this, "Rapport sans valeurs privées copié",
            android.widget.Toast.LENGTH_SHORT).show();
    }

    private GradientDrawable shape(int color, int radius, int line) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        drawable.setStroke(dp(1), line);
        return drawable;
    }

    private TextView label(String value, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    private void add(LinearLayout root, View item, int topMargin) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(topMargin);
        root.addView(item, p);
    }

    private LinearLayout panel(LinearLayout root, int topMargin) {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        view.setPadding(dp(16), dp(16), dp(16), dp(16));
        view.setBackground(shape(SURFACE, 21, LINE));
        add(root, view, topMargin);
        return view;
    }

    private LinearLayout horizontal(LinearLayout root) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        add(root, row, 7);
        return row;
    }

    private android.content.SharedPreferences zonePrefs() {
        return getSharedPreferences("kooma_grid_zones_v1", MODE_PRIVATE);
    }

    private int countZoneSets() {
        int n = 0;
        for (String key : zonePrefs().getAll().keySet()) if (key.startsWith("set_")) n++;
        return n;
    }

    private void migrateLegacyZones() {
        android.content.SharedPreferences p = zonePrefs();
        String old = p.getString("grid", "");
        String data = p.getString("zones", "");
        if (old.isEmpty()) return;
        android.content.SharedPreferences.Editor edit = p.edit();
        if (old.matches("[A-Za-z0-9_-]{43}") && !data.isEmpty() && !p.contains("set_" + old))
            edit.putString("set_" + old, data);
        edit.remove("grid").remove("zones").apply();
    }

    private boolean zoneIdle() {
        return activeCells != null && gridIdentity != null && !capturing && !analyzing && !snapshotBusy;
    }

    private void bindDrawnZones() {
        gridIdentity = MapZones.fingerprint(activeCells, activeWidth, activeHeight,
            activeResolution, activeXMin, activeYMin);
        migrateLegacyZones();
        drawnZones = MapZones.decode(zonePrefs().getString("set_" + gridIdentity, ""), activeWidth, activeHeight);
        selectedDrawn = firstX = firstY = -1;
        drawingZone = false;
        refreshDrawnZones();
    }

    private void refreshDrawnZones() {
        if (drawnZoneList == null) return;
        boolean idle = zoneIdle();
        drawZoneButton.setEnabled(idle && (drawingZone || drawnZones.size() < MapZones.LIMIT));
        drawZoneButton.setText(drawingZone ? "Annuler le tracé" : "Définir une zone");
        deleteDrawnButton.setEnabled(idle && !drawingZone && selectedDrawn >= 0 && selectedDrawn < drawnZones.size());
        if (gridIdentity == null)
            drawnZoneStatus.setText("Charge une grille décodée pour définir des zones.");
        else if (drawingZone)
            drawnZoneStatus.setText(firstX < 0 ? "Touche un premier coin du rectangle sur la grille."
                : "Touche le coin opposé sur la grille.");
        else
            drawnZoneStatus.setText(drawnZones.size() + "/" + MapZones.LIMIT + " zone(s) manuelle(s) • coordonnées de cellules uniquement. Pas de nettoyage par zone.");
        drawnZoneList.removeAllViews();
        for (int i = 0; i < drawnZones.size(); i++) {
            final int index = i;
            MapZones.Zone z = drawnZones.get(i);
            Button b = button(drawnZoneList, (i == selectedDrawn ? "✓ " : "") + z.name
                + " • " + (z.right-z.left) + " × " + (z.bottom-z.top) + " cellules");
            b.setEnabled(idle && !drawingZone);
            b.setOnClickListener(v -> {
                if (!zoneIdle() || drawingZone) return;
                selectedDrawn = index;
                refreshDrawnZones();
            });
        }
        mapView.invalidate();
    }

    private void toggleZoneDrawing() {
        if (!zoneIdle()) return;
        drawingZone = !drawingZone;
        firstX = firstY = -1;
        refreshDrawnZones();
    }

    private void zoneTap(MapGridRasterizer.Sample sample) {
        if (!drawingZone || !zoneIdle() || sample == null) return;
        if (firstX < 0) {
            firstX = sample.x;
            firstY = sample.y;
            refreshDrawnZones();
            return;
        }
        final int x1 = firstX, y1 = firstY, x2 = sample.x, y2 = sample.y;
        final String identity = gridIdentity;
        drawingZone = false;
        firstX = firstY = -1;
        refreshDrawnZones();
        android.widget.EditText name = new android.widget.EditText(this);
        name.setSingleLine(true);
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(40)});
        name.setHint("Ex. Salon");
        new android.app.AlertDialog.Builder(this).setTitle("Nom de la zone manuelle")
            .setView(name).setNegativeButton("Annuler", null)
            .setPositiveButton("Enregistrer", (dialog, which) -> {
                if (!zoneIdle() || !identity.equals(gridIdentity) || drawnZones.size() >= MapZones.LIMIT) return;
                try {
                    MapZones.Zone z = new MapZones.Zone(name.getText().toString(), x1,y1,x2,y2,activeWidth,activeHeight);
                    addDrawnZone(identity,z);
                } catch (IllegalArgumentException invalid) {
                    android.widget.Toast.makeText(this, "Nom ou zone invalide", android.widget.Toast.LENGTH_SHORT).show();
                }
            }).show();
    }

    private void addDrawnZone(String identity, MapZones.Zone zone) {
        if (!zoneIdle() || !identity.equals(gridIdentity) || drawnZones.size() >= MapZones.LIMIT) return;
        if (!zonePrefs().contains("set_" + identity) && countZoneSets() >= MAX_ZONE_SETS) {
            android.widget.Toast.makeText(this, "Limite de 12 ensembles atteinte. Supprime les zones d'une ancienne grille pour libérer un ensemble.", android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        drawnZones.add(zone);
        selectedDrawn = drawnZones.size()-1;
        persistDrawnZones();
    }

    private void persistDrawnZones() {
        android.content.SharedPreferences.Editor edit = zonePrefs().edit();
        if (drawnZones.isEmpty()) edit.remove("set_" + gridIdentity);
        else edit.putString("set_" + gridIdentity, MapZones.encode(drawnZones));
        edit.apply();
        refreshDrawnZones();
        refreshSnapshotButtons();
    }

    private void confirmClearZoneLibrary() {
        if (capturing || analyzing || snapshotBusy) return;
        new android.app.AlertDialog.Builder(this).setTitle("Effacer toutes les annotations ?")
            .setMessage("Les rectangles et leurs noms seront supprimés pour toutes les grilles, y compris celles qui ne sont plus disponibles. Les cinq cartes et les anciens brouillons de noms seront conservés. Cette action est irréversible.")
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Effacer", (d,w) -> {
                if (capturing || analyzing || snapshotBusy) return;
                zonePrefs().edit().clear().apply();
                drawnZones.clear();
                selectedDrawn = firstX = firstY = -1;
                drawingZone = false;
                refreshDrawnZones();
                refreshSnapshotButtons();
            }).show();
    }

    private void deleteDrawnZone() {
        if (!zoneIdle() || drawingZone || selectedDrawn < 0 || selectedDrawn >= drawnZones.size()) return;
        final String identity = gridIdentity;
        final MapZones.Zone zone = drawnZones.get(selectedDrawn);
        new android.app.AlertDialog.Builder(this).setTitle("Supprimer " + zone.name + " ?")
            .setMessage("Seul le rectangle local sera supprimé.")
            .setNegativeButton("Annuler",null)
            .setPositiveButton("Supprimer",(d,w) -> {
                if (!zoneIdle() || !identity.equals(gridIdentity)) return;
                drawnZones.remove(zone);
                selectedDrawn = -1;
                persistDrawnZones();
            }).show();
    }

    private void refreshZones() {
        if (zonesLabel == null || zoneChoices == null) return;
        java.util.List<KoomaDraftStore.Draft> list =
            new KoomaDraftStore(this).read(KoomaDraftStore.ZONES);
        zoneChoices.removeAllViews();
        if (list.isEmpty()) {
            zonesLabel.setText("Aucune zone en brouillon. Ajoute d'abord un nom depuis l'onglet Carte.");
            selectedZoneIndex = -1;
            selectedZoneLabel.setText("Aucune zone choisie • sélection cartographique indisponible.");
            return;
        }
        zonesLabel.setText(list.size() + " étiquette(s) locale(s) • touche un nom pour le sélectionner visuellement :");
        if (selectedZoneIndex >= list.size()) selectedZoneIndex = -1;
        for (int i = 0; i < list.size(); i++) {
            final int chosen = i;
            KoomaDraftStore.Draft draft = list.get(i);
            boolean active = chosen == selectedZoneIndex;
            Button chip = new Button(this);
            chip.setAllCaps(false);
            chip.setTextSize(13);
            chip.setText(draft.name + "  •  " + draft.detail);
            chip.setTextColor(active ? Color.WHITE : DARK_GREEN);
            chip.setBackground(shape(active ? GREEN : PALE, 12, LINE));
            chip.setContentDescription("Brouillon " + draft.name
                + (active ? " sélectionné" : " à sélectionner") + ", aucune zone réelle sur la carte");
            chip.setOnClickListener(v -> {
                selectedZoneIndex = chosen;
                refreshZones();
            });
            add(zoneChoices, chip, 6);
        }
        if (selectedZoneIndex < 0) {
            selectedZoneLabel.setText("Aucune étiquette sélectionnée. La sélection ne commande pas le robot.");
        } else {
            selectedZoneLabel.setText("Étiquette choisie : " + list.get(selectedZoneIndex).name
                + ". Aucun contour réel, aucune zone interdite et aucune commande envoyée au robot.");
        }
    }

    @Override protected void onResume() {
        super.onResume();
        refreshZones();
    }

    private Button button(LinearLayout root, String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setTextColor(DARK_GREEN);
        b.setBackground(shape(PALE, 15, LINE));
        b.setMinHeight(dp(52));
        add(root, b, 9);
        return b;
    }

    private Button smallButton(LinearLayout row, String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setTextColor(DARK_GREEN);
        b.setBackground(shape(PALE, 12, LINE));
        b.setMinHeight(dp(49));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(51), 1f);
        p.setMargins(dp(2), dp(3), dp(2), dp(3));
        row.addView(b, p);
        return b;
    }

    private void setToolsEnabled(boolean available) {
        for (Button b : new Button[]{zoomInBtn,zoomOutBtn,zoomFitBtn,rotateBtn,paletteBtn,exportBtn})
            if (b != null) b.setEnabled(available);
    }

    private void setActiveGrid(byte[] cells, int width, int height) {
        activeCells = cells;
        gridIdentity = null;
        drawnZones = new java.util.ArrayList<>();
        selectedDrawn = firstX = firstY = -1;
        drawingZone = false;
        activeResolution = activeXMin = activeYMin = Double.NaN;
        mapView.setZoom(1f);
        activeWidth = width;
        activeHeight = height;
        turns = 0;
        paletteMode = MapGridRasterizer.GRAYSCALE;
        setToolsEnabled(cells != null);
        cellLabel.setText(cells == null
            ? "Touchez une cellule d'une grille pour lire sa valeur brute."
            : "Touchez la grille pour obtenir la coordonnée et l'octet d'origine.");
        if (cells == null) mapView.setPreview(null);
        else renderActiveGrid();
        updateModeLabel();
        refreshSnapshotButtons();
        refreshDrawnZones();
    }

    private void renderActiveGrid() {
        if (activeCells == null) return;
        MapGridRasterizer.Preview preview =
            MapGridRasterizer.rasterize(activeCells, activeWidth, activeHeight, 600, turns, paletteMode);
        mapView.setPreview(preview);
        updateModeLabel();
        cellLabel.setText("Orientation manuelle uniquement. Touchez une cellule pour lire sa valeur.");
    }

    private void updateModeLabel() {
        if (modeLabel == null || mapView == null) return;
        if (activeCells == null) {
            modeLabel.setText("Aucune carte chargée • zoom 1×");
            return;
        }
        String palette = paletteMode == 0 ? "Gris brut" : paletteMode == 1
            ? "Gris inversé" : "Fausses couleurs";
        modeLabel.setText("Rotation visuelle : " + (turns * 90) + "° • "
            + palette + " • zoom " + String.format(java.util.Locale.FRANCE, "%.1f", mapView.zoom)
            + "× • glisser pour déplacer quand zoomé");
    }

    private void confirmExportPng() {
        if (activeCells == null || mapView.previewBitmap == null) return;
        new android.app.AlertDialog.Builder(this)
            .setTitle("Exporter un aperçu privé ?")
            .setMessage("L'image peut révéler le plan de votre domicile. Elle contient uniquement "
                + "les valeurs brutes, sans classification des murs. Aucune transmission automatique : "
                + "vous choisirez un fichier sur votre téléphone.")
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Choisir le fichier", (dialog, which) -> {
                Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                intent.setType("image/png");
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.putExtra(Intent.EXTRA_TITLE, "KOOMA-I-carte-brute.png");
                try { startActivityForResult(intent, REQUEST_PNG); }
                catch (android.content.ActivityNotFoundException error) {
                    importResult.setText("Enregistrement indisponible sur ce téléphone.");
                }
            }).show();
    }

    private void savePng(Uri uri) {
        final Bitmap bitmap = mapView.previewBitmap;
        if (bitmap == null) return;
        io.execute(() -> {
            boolean written = false;
            try (java.io.OutputStream output = getContentResolver().openOutputStream(uri, "wt")) {
                if (output == null) throw new java.io.IOException("Fichier inaccessible");
                written = bitmap.compress(Bitmap.CompressFormat.PNG, 100, output);
            } catch (Exception ignored) { written = false; }
            boolean done = written;
            runOnUiThread(() -> {
                if (destroyed) return;
                android.widget.Toast.makeText(this, done ? "Aperçu PNG enregistré dans le dossier choisi"
                    : "Export PNG impossible", android.widget.Toast.LENGTH_LONG).show();
            });
        });
    }

    private TextView title(LinearLayout root, String value, int sp, int color) {
        TextView t = label(value, sp, color, false);
        add(root, t, 8);
        return t;
    }

    private void openDocument(int requestCode, String[] types) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("*/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.putExtra(Intent.EXTRA_MIME_TYPES, types);
        try { startActivityForResult(intent, requestCode); }
        catch (android.content.ActivityNotFoundException error) {
            importResult.setText("Impossible d'ouvrir le sélecteur de fichiers.");
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == REQUEST_PNG) {
            if (result == RESULT_OK && data != null && data.getData() != null) savePng(data.getData());
            return;
        }
        if ((request != REQUEST_TXT && request != REQUEST_MAP_JSON)
                || result != RESULT_OK || data == null || data.getData() == null) return;
        if (capturing || analyzing || snapshotBusy) {
            android.widget.Toast.makeText(this, "Une opération cartographique est déjà en cours",
                android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        final Uri uri = data.getData();
        importResult.setText("Analyse locale en cours…");
        analyzing = true;
        updateCaptureButtons();
        io.execute(() -> {
            try {
                processImportedData(readBounded(uri), request);
            } catch (Exception error) {
                showImportError(error);
            }
        });
    }

    private void analyzeInBackground(String raw, int request) {
        analyzing = true;
        updateCaptureButtons();
        io.execute(() -> {
            try {
                processImportedData(raw, request);
            } catch (Exception error) {
                showImportError(error);
            }
        });
    }

    /** Shared processing for voluntary file imports and one-shot in-memory handoffs. */
    private void processImportedData(String raw, int request) throws Exception {
        DecodedMap decoded = null;
        String message;
        if (request == REQUEST_TXT) {
            String report = MapPayloadInspector.inspect(raw);
            java.util.List<MapExportBlocks.Block> blocks = MapExportBlocks.extract(raw);
            int invalidCandidates = 0;
            int decodedId = -1;
            for (MapExportBlocks.Block block : blocks) {
                try {
                    DecodedMap match = decodeDocument(block.payload);
                    if (match != null) {
                        decoded = match;
                        decodedId = block.id;
                        break;
                    }
                } catch (Exception malformed) {
                    // Map candidates are not necessarily structured MapEntity data.
                    invalidCandidates++;
                }
            }
            if (decoded != null) {
                message = report + "\n\nGrille Base64/LZ4 décodable trouvée dans le bloc "
                        + decodedId + ". Les octets ne sont pas interprétés comme des murs.";
            } else {
                message = report + "\n\nAucune grille complète et décodable dans cet échantillon. "
                        + blocks.size() + " bloc(s) candidat(s) examiné(s)"
                        + (invalidCandidates > 0
                           ? ", " + invalidCandidates + " format(s) incompatible(s)." : ".")
                        + "\nIl peut exister une carte transmise par un autre canal.";
            }
        } else {
            decoded = decodeDocument(raw);
            if (decoded == null)
                throw new IllegalArgumentException(
                    "Aucun objet de carte complet (width, height, map) trouvé dans le JSON");
            message = "Données Base64/LZ4 décodées depuis un fichier local.";
        }
        final DecodedMap finalDecoded = decoded;
        final String resultMessage = message;
        runOnUiThread(() -> {
            if (destroyed) return;
            if (finalDecoded != null) {
                setActiveGrid(finalDecoded.cells, finalDecoded.width, finalDecoded.height);
                activeResolution = finalDecoded.resolution;
                activeXMin = finalDecoded.xMin;
                activeYMin = finalDecoded.yMin;
                bindDrawnZones();
                statistics.setText(finalDecoded.analysis);
                heading.setText("GRILLE DÉCODÉE — sens des octets inconnu");
                metadata.setText(finalDecoded.info);
                importResult.setText(resultMessage
                        + "\n0 = noir, 255 = blanc en mode gris brut. "
                        + "Orientation physique et valeurs non validées.");
            } else {
                if (activeCells == null) {
                    heading.setText("AUCUNE GRILLE DÉCODABLE");
                    metadata.setText("Les données reçues ne contiennent pas de grille Base64/LZ4 validée.");
                }
                importResult.setText(resultMessage);
            }
            unlock();
        });
    }

    private void showImportError(Exception error) {
        String message = error instanceof IllegalArgumentException
            ? error.getMessage() : "Fichier ou données non compatibles";
        runOnUiThread(() -> {
            if (destroyed) return;
            importResult.setText("Analyse impossible : " + message
                    + ". L'affichage précédent est conservé.");
            unlock();
        });
    }

    private static final class DecodedMap {
        final byte[] cells;
        final int width, height;
        final String analysis, info;
        final double resolution, xMin, yMin;
        DecodedMap(byte[] cells, int width, int height, String analysis, String info,
                   double resolution, double xMin, double yMin) {
            this.resolution = resolution;
            this.xMin = xMin;
            this.yMin = yMin;
            this.cells = cells;
            this.width = width;
            this.height = height;
            this.analysis = analysis;
            this.info = info;
        }
    }

    /** Decodes only complete MapEntity-like documents; has no networking or robot commands. */
    private static DecodedMap decodeDocument(String raw) throws Exception {
        JSONObject obj = MapDocumentParser.find(raw);
        if (obj == null) return null;
        int width = integerField(obj, "width");
        int height = integerField(obj, "height");
        Object payload = obj.opt("map");
        if (!(payload instanceof String) || ((String)payload).isEmpty())
            throw new IllegalArgumentException("Champ map (Base64) manquant");
        byte[] cells = MapGridDecoder.decodeBase64Lz4((String)payload, width, height);
        MapGridRasterizer.Preview preview = MapGridRasterizer.rasterize(cells, width, height, 600);
        String analysis = MapGridStatistics.summarize(cells, 8);
        String info = width + " × " + height + " cellules ; aperçu "
                + preview.width + " × " + preview.height + "."
                + optionalNumber(obj, "resolution")
                + optionalNumber(obj, "x_min")
                + optionalNumber(obj, "y_min");
        return new DecodedMap(cells, width, height, analysis, info,
            rawNumber(obj, "resolution"), rawNumber(obj, "x_min"), rawNumber(obj, "y_min"));
    }

    private String readBounded(Uri uri) throws Exception {
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) throw new java.io.IOException("Fichier inaccessible");
            ByteArrayOutputStream data = new ByteArrayOutputStream();
            byte[] block = new byte[8192];
            int count;
            while ((count = in.read(block)) != -1) {
                if (count > MAX_IMPORT_BYTES - data.size())
                    throw new IllegalArgumentException("Fichier trop volumineux (limite 6 Mio)");
                data.write(block, 0, count);
            }
            return new String(data.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static int integerField(JSONObject obj, String key) {
        Object value = obj.opt(key);
        if (!(value instanceof Number)) throw new IllegalArgumentException("Champ " + key + " entier manquant");
        double number = ((Number)value).doubleValue();
        if (!Double.isFinite(number) || number != Math.rint(number) || number < 1 || number > 4194304)
            throw new IllegalArgumentException("Champ " + key + " invalide");
        return (int)number;
    }

    private static double rawNumber(JSONObject obj, String key) {
        Object value = obj.opt(key);
        if (!(value instanceof Number)) return Double.NaN;
        double number = ((Number)value).doubleValue();
        return Double.isFinite(number) ? number : Double.NaN;
    }

    private static String rawGeometry(double resolution, double xMin, double yMin) {
        return (Double.isFinite(resolution) ? " • resolution (brut) : " + resolution : "")
            + (Double.isFinite(xMin) ? " • x_min (brut) : " + xMin : "")
            + (Double.isFinite(yMin) ? " • y_min (brut) : " + yMin : "");
    }

    private static String optionalNumber(JSONObject obj, String key) {
        Object value = obj.opt(key);
        if (!(value instanceof Number)) return "";
        double number = ((Number)value).doubleValue();
        if (!Double.isFinite(number)) return "";
        return " • " + key + " (brut) : " + value;
    }

    // Private internal no-backup storage: never included in Android Auto Backup.
    private android.util.AtomicFile snapshotFile(int slot) {
        if (slot < 0 || slot >= MAP_SLOTS) throw new IllegalArgumentException("Emplacement invalide");
        String filename = slot == 0 ? "kooma-map-v1.bin" : "kooma-map-slot-" + (slot+1) + ".bin";
        return new android.util.AtomicFile(new java.io.File(getNoBackupFilesDir(), filename));
    }

    private boolean snapshotExists(int slot) {
        java.io.File base = snapshotFile(slot).getBaseFile();
        return base.isFile() || new java.io.File(base.getPath() + ".bak").isFile();
    }

    private void refreshSnapshotButtons() {
        if (snapshotStatus == null || deleteSnapshotButton == null) return;
        boolean exists = snapshotExists(snapshotSlot);
        int used = 0;
        for (int i=0;i<MAP_SLOTS;i++) if (snapshotExists(i)) used++;
        boolean idle = !capturing && !analyzing && !snapshotBusy;
        saveSnapshotButton.setEnabled(idle && activeCells != null);
        loadSnapshotButton.setEnabled(idle && exists);
        deleteSnapshotButton.setEnabled(idle && exists);
        if (snapshotSelector != null) snapshotSelector.setEnabled(idle);
        if (clearZoneLibraryButton != null) clearZoneLibraryButton.setEnabled(idle && countZoneSets() > 0);
        snapshotStatus.setText(snapshotBusy ? "Opération locale en cours…"
            : "Carte " + (snapshotSlot+1) + " : " + (exists ? "sauvegardée" : "vide")
                + " • " + used + "/" + MAP_SLOTS + " emplacements utilisés.");
    }

    private void confirmSaveSnapshot() {
        if (capturing || analyzing || snapshotBusy || activeCells == null) return;
        final int slot = snapshotSlot;
        new android.app.AlertDialog.Builder(this)
            .setTitle("Sauvegarder dans Carte " + (slot+1) + " ?")
            .setMessage((snapshotExists(slot) ? "La grille précédente de cet emplacement sera remplacée. " : "")
                + "Stockage privé, aucun transfert réseau. Les zones restent liées à leur grille exacte.")
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Sauvegarder", (dialog, which) -> saveSnapshot(slot))
            .show();
    }

    private void saveSnapshot(int slot) {
        if (capturing || analyzing || snapshotBusy || activeCells == null) return;
        final MapSnapshot snapshot = new MapSnapshot(activeWidth, activeHeight,
            System.currentTimeMillis(), activeCells, activeResolution, activeXMin, activeYMin);
        snapshotBusy = true;
        updateCaptureButtons();
        io.execute(() -> {
            android.util.AtomicFile file = snapshotFile(slot);
            java.io.FileOutputStream out = null;
            boolean saved = false;
            try {
                out = file.startWrite();
                snapshot.write(out);
                file.finishWrite(out);
                out = null;
                try (InputStream in = file.openRead()) {
                    MapSnapshot verified = MapSnapshot.read(in);
                    saved = verified.width == snapshot.width && verified.height == snapshot.height
                        && verified.savedAt == snapshot.savedAt
                        && Double.compare(verified.resolution, snapshot.resolution) == 0
                        && Double.compare(verified.xMin, snapshot.xMin) == 0
                        && Double.compare(verified.yMin, snapshot.yMin) == 0
                        && java.util.Arrays.equals(verified.cells, snapshot.cells);
                }
            } catch (Exception failure) {
                if (out != null) file.failWrite(out);
            }
            final boolean ok = saved;
            runOnUiThread(() -> {
                if (destroyed) return;
                snapshotBusy = false;
                updateCaptureButtons();
                snapshotStatus.setText(ok ? "Grille sauvegardée et relue avec succès."
                    : "La sauvegarde n'a pas pu être vérifiée.");
            });
        });
    }

    private void loadSnapshot() {
        if (capturing || analyzing || snapshotBusy) return;
        snapshotBusy = true;
        updateCaptureButtons();
        final int slot = snapshotSlot;
        io.execute(() -> {
            MapSnapshot snapshot = null;
            String analysis = null;
            try (InputStream in = snapshotFile(slot).openRead()) {
                snapshot = MapSnapshot.read(in);
                analysis = MapGridStatistics.summarize(snapshot.cells, 8);
            } catch (Exception failure) {
                snapshot = null;
            }
            final MapSnapshot loaded = snapshot;
            final String summary = analysis;
            runOnUiThread(() -> {
                if (destroyed) return;
                if (loaded != null) {
                    setActiveGrid(loaded.cells, loaded.width, loaded.height);
                    activeResolution = loaded.resolution;
                    activeXMin = loaded.xMin;
                    activeYMin = loaded.yMin;
                    bindDrawnZones();
                    heading.setText("CARTE " + (slot+1) + " SAUVEGARDÉE — PAS EN DIRECT");
                    String date = java.text.DateFormat.getDateTimeInstance().format(
                        new java.util.Date(loaded.savedAt));
                    metadata.setText(loaded.width + " × " + loaded.height + " cellules • enregistrée le " + date
                        + rawGeometry(activeResolution, activeXMin, activeYMin));
                    statistics.setText(summary);
                    importResult.setText("Grille locale relue. Valeurs brutes, orientation et sens physiques non validés. Aucun contact avec le robot.");
                }
                snapshotBusy = false;
                updateCaptureButtons();
                snapshotStatus.setText(loaded != null ? "Sauvegarde ouverte et intégrité vérifiée."
                    : "Lecture impossible : sauvegarde absente, incompatible ou altérée. L'aperçu précédent est conservé.");
            });
        });
    }

    private void confirmDeleteSnapshot() {
        if (capturing || analyzing || snapshotBusy) return;
        final int slot = snapshotSlot;
        new android.app.AlertDialog.Builder(this)
            .setTitle("Supprimer Carte " + (slot+1) + " ?")
            .setMessage("Seule la sauvegarde de KOOMA-I sur ce téléphone sera supprimée. Aucune commande ne sera envoyée au robot. L'aperçu ouvert, le cas échéant, reste temporairement en mémoire.")
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Supprimer", (dialog, which) -> {
                if (capturing || analyzing || snapshotBusy) return;
                snapshotFile(slot).delete();
                refreshSnapshotButtons();
            }).show();
    }

    private void unlock() {
        analyzing = false;
        updateCaptureButtons();
    }

    private void clearPreview() {
        if (capturing || analyzing || snapshotBusy) return;
        setActiveGrid(null, 0, 0);
        heading.setText("AUCUNE CARTE CHARGÉE");
        metadata.setText("Aucune grille réelle disponible. Importez un fichier LiDAR provenant du robot.");
        importResult.setText("Aucun fichier chargé. Aucun ordre envoyé au robot.");
        statistics.setText("Statistiques : aucune grille chargée.");
    }

    private int dp(int value) {
        return (int)(getResources().getDisplayMetrics().density * value + .5f);
    }

    private int dp(float value) {
        return (int)(getResources().getDisplayMetrics().density * value + .5f);
    }

    private final class MapPreviewView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Bitmap previewBitmap;
        private MapGridRasterizer.Preview preview;
        private final RectF destination = new RectF();
        private float zoom = 1f, offsetX, offsetY, lastX, lastY, downX, downY;
        private boolean dragged;

        MapPreviewView() {
            super(MapActivity.this);
            setContentDescription("Aucune grille cartographique importée");
        }

        void setPreview(MapGridRasterizer.Preview data) {
            preview = data;
            previewBitmap = data == null ? null
                : Bitmap.createBitmap(data.argb, data.width, data.height, Bitmap.Config.ARGB_8888);
            offsetX = offsetY = 0;
            if (data == null) zoom = 1f;
            setContentDescription(data == null
                ? "Aucune carte chargée"
                : "Grille brute en niveaux de gris ou palette expérimentale. Utilisez les boutons pour le zoom.");
            invalidate();
        }

        void setZoom(float target) {
            zoom = Math.max(1f, Math.min(4f, target));
            if (zoom <= 1f) offsetX = offsetY = 0;
            invalidate();
        }

        @Override public boolean performClick() {
            super.performClick();
            return true;
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            if (previewBitmap == null || preview == null) return super.onTouchEvent(event);
            float x = event.getX(), y = event.getY();
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = lastX = x;
                    downY = lastY = y;
                    dragged = false;
                    if (zoom > 1f) getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (Math.abs(x - downX) > dp(7) || Math.abs(y - downY) > dp(7))
                        dragged = true;
                    if (zoom > 1f && dragged) {
                        float scale = Math.min((getWidth() - dp(12)) / (float) previewBitmap.getWidth(),
                                               (getHeight() - dp(12)) / (float) previewBitmap.getHeight());
                        float pictureW = previewBitmap.getWidth() * scale * zoom;
                        float pictureH = previewBitmap.getHeight() * scale * zoom;
                        float maxPanX = Math.max(0f, (pictureW - getWidth()) / 2f + dp(15));
                        float maxPanY = Math.max(0f, (pictureH - getHeight()) / 2f + dp(15));
                        offsetX = Math.max(-maxPanX, Math.min(maxPanX, offsetX + x - lastX));
                        offsetY = Math.max(-maxPanY, Math.min(maxPanY, offsetY + y - lastY));
                        invalidate();
                    }
                    lastX = x; lastY = y;
                    return true;
                case MotionEvent.ACTION_UP:
                    if (!dragged && destination.contains(x, y)) {
                        int pixelX = Math.min(preview.width - 1,
                            (int)((x - destination.left) * preview.width / destination.width()));
                        int pixelY = Math.min(preview.height - 1,
                            (int)((y - destination.top) * preview.height / destination.height()));
                        MapGridRasterizer.Sample sample = preview.sample(activeCells, pixelX, pixelY);
                        if (drawingZone) zoneTap(sample);
                        else if (sample != null && cellLabel != null)
                            cellLabel.setText("Cellule brute x=" + sample.x + ", y=" + sample.y
                                + " (origine 0) • valeur = " + sample.value
                                + ". Aucune interprétation mur/sol.");
                        performClick();
                    }
                    getParent().requestDisallowInterceptTouchEvent(false);
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    getParent().requestDisallowInterceptTouchEvent(false);
                    return true;
                default:
                    return super.onTouchEvent(event);
            }
        }

        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            c.drawColor(PALE);
            if (previewBitmap != null) {
                float scale = Math.min((getWidth() - dp(12)) / (float) previewBitmap.getWidth(),
                                       (getHeight() - dp(12)) / (float) previewBitmap.getHeight());
                float drawW = previewBitmap.getWidth() * scale * zoom;
                float drawH = previewBitmap.getHeight() * scale * zoom;
                destination.set((getWidth() - drawW) / 2f + offsetX,
                                (getHeight() - drawH) / 2f + offsetY,
                                (getWidth() + drawW) / 2f + offsetX,
                                (getHeight() + drawH) / 2f + offsetY);
                c.save();
                c.clipRect(0, 0, getWidth(), getHeight());
                paint.setFilterBitmap(false);
                paint.setStyle(Paint.Style.FILL);
                c.drawBitmap(previewBitmap, null, destination, paint);
                for (int i = 0; i < drawnZones.size(); i++) {
                    MapZones.Zone zone = drawnZones.get(i);
                    float[] a = zone.display(activeWidth, activeHeight, turns);
                    RectF rect = new RectF(destination.left+a[0]*destination.width(), destination.top+a[1]*destination.height(),
                        destination.left+a[2]*destination.width(), destination.top+a[3]*destination.height());
                    paint.setColor(i == selectedDrawn ? 0x7008BF96 : 0x4808BF96);
                    c.drawRect(rect,paint);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(dp(i == selectedDrawn ? 3 : 2));
                    paint.setColor(i == selectedDrawn ? 0xFFFFB340 : DARK_GREEN);
                    c.drawRect(rect,paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                c.restore();
                return;
            }
            // Empty-state illustration only: no invented floor plan or robot position.
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.rgb(222, 239, 230));
            for (int x = dp(26); x < getWidth(); x += dp(26))
                for (int y = dp(23); y < getHeight(); y += dp(26))
                    c.drawCircle(x, y, dp(1.15f), paint);
            paint.setColor(Color.WHITE);
            c.drawCircle(cx, cy - dp(40), dp(70), paint);
            paint.setColor(GREEN);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(4));
            c.drawRoundRect(cx - dp(30), cy - dp(70), cx + dp(30),
                            cy - dp(10), dp(12), dp(12), paint);
            c.drawLine(cx - dp(23), cy - dp(30), cx + dp(23), cy - dp(30), paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(TEXT);
            paint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            paint.setTextSize(dp(16));
            String line = "AUCUNE CARTE IMPORTÉE";
            c.drawText(line, cx - paint.measureText(line) / 2f, cy + dp(70), paint);
            paint.setTypeface(Typeface.DEFAULT);
            paint.setColor(MUTED);
            paint.setTextSize(dp(12));
            String help = "Importez un fichier LiDAR local";
            c.drawText(help, cx - paint.measureText(help) / 2f, cy + dp(94), paint);
        }
    }

    /** Only real samples, displayed on a separate, uncalibrated scatter plot. */
    private final class PositionPlot extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private java.util.List<VeniiClient.PositionPoint> points = java.util.Collections.emptyList();
        PositionPlot() { super(MapActivity.this); }
        void setPoints(java.util.List<VeniiClient.PositionPoint> samples) {
            points = new java.util.ArrayList<>(samples);
            setContentDescription("Graphique brut : " + points.size() + " points reçus, axes non calibrés");
            invalidate();
        }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float left = dp(36), right = getWidth() - dp(22);
            float top = dp(22), bottom = getHeight() - dp(30);
            if (right <= left || bottom <= top) return;
            p.setStyle(Paint.Style.FILL);
            p.setTextSize(dp(12));
            p.setColor(MUTED);
            if (points.isEmpty()) {
                p.setTextAlign(Paint.Align.CENTER);
                canvas.drawText("Aucune position reçue", getWidth()/2f, getHeight()/2f, p);
                p.setTextAlign(Paint.Align.LEFT);
                return;
            }
            double norm = 1;
            for (VeniiClient.PositionPoint point : points)
                norm = Math.max(norm, Math.max(Math.abs(point.x), Math.abs(point.y)));
            double minX = Double.POSITIVE_INFINITY, maxX = Double.NEGATIVE_INFINITY;
            double minY = Double.POSITIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
            for (VeniiClient.PositionPoint point : points) {
                double x = point.x/norm, y = point.y/norm;
                minX = Math.min(minX, x); maxX = Math.max(maxX, x);
                minY = Math.min(minY, y); maxY = Math.max(maxY, y);
            }
            double span = Math.max(maxX-minX, maxY-minY);
            double cx = (minX+maxX)/2, cy = (minY+maxY)/2;
            double radius = Math.min(right-left, bottom-top)*0.42;
            p.setColor(LINE); p.setStrokeWidth(dp(1));
            canvas.drawLine(left, bottom, right, bottom, p);
            canvas.drawLine(left, bottom, left, top, p);
            p.setColor(MUTED);
            canvas.drawText("x brut", right-dp(32), bottom+dp(18), p);
            canvas.drawText("y", left-dp(18), top+dp(8), p);
            for (int i=0;i<points.size();i++) {
                VeniiClient.PositionPoint point = points.get(i);
                double dx = span == 0 ? 0 : (point.x/norm-cx)/span;
                double dy = span == 0 ? 0 : (point.y/norm-cy)/span;
                float x = (left+right)/2f + (float)(2*radius*dx);
                float y = (top+bottom)/2f - (float)(2*radius*dy);
                p.setColor(i==points.size()-1 ? DARK_GREEN : GREEN);
                canvas.drawCircle(x, y, dp(i==points.size()-1 ? 6 : 3), p);
            }
            p.setColor(MUTED);
            canvas.drawText(points.size() + " échantillon(s)", left, top-dp(5), p);
        }
    }

    @Override protected void onPause() {
        if (polling) pollCancelled = true;
        super.onPause();
    }

    @Override protected void onDestroy() {
        pollCancelled = true;
        destroyed = true;
        io.shutdownNow();
        super.onDestroy();
    }
}
