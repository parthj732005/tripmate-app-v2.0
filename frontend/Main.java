import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.animation.FadeTransition;
import javafx.util.Duration;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.concurrent.CompletableFuture;

public class Main extends Application {
    private boolean darkTheme = true;
    private Scene scene;
    private static final int CONNECTION_TIMEOUT = 30000; 
    private static final int CHATBOT_TIMEOUT = 60000; 
    private static final String BACKEND_URL = "http://localhost:5000";

    private VBox graphChartContainer;
    private Button graphRefreshBtn;

    @Override
    public void start(Stage primaryStage) {
        BorderPane root = new BorderPane();
        TabPane tabPane = new TabPane();

        Tab homeTab = new Tab("🏠 Home");
        homeTab.setClosable(false);
        homeTab.setContent(createHomePage());

        Tab searchTab = new Tab("🔎 Search");
        searchTab.setClosable(false);
        searchTab.setContent(createSearchPage());

        Tab chatTab = new Tab("💬 Chat Assistant");
        chatTab.setClosable(false);
        chatTab.setContent(createChatPage());

        Tab graphTab = new Tab("📊 Trends");
        graphTab.setClosable(false);
        graphTab.setContent(createGraphPage());

        tabPane.getSelectionModel().selectedItemProperty().addListener((obs, oldTab, newTab) -> {
            if (newTab == graphTab && graphChartContainer != null && graphRefreshBtn != null) {
                loadChartData(graphChartContainer, graphRefreshBtn);
            }
        });

        tabPane.getTabs().addAll(homeTab, searchTab, chatTab, graphTab);
        root.setCenter(tabPane);

        scene = new Scene(root, 1200, 800);
        applyStyles();

        primaryStage.setTitle("TripMate - Travel Assistant");
        try {
            primaryStage.getIcons().add(new Image(getClass().getResource("/resources/icon.png").toExternalForm()));
        } catch (Exception e) {
            System.err.println("Icon not found, using default");
        }
        primaryStage.setScene(scene);
        primaryStage.show();
    }

    private void applyStyles() {
        scene.getStylesheets().clear();
        String themeFile = darkTheme ? "/resources/dark_theme.css" : "/resources/light_theme.css";
        try {
            scene.getStylesheets().add(getClass().getResource(themeFile).toExternalForm());
        } catch (Exception e) {
            System.err.println("CSS file not found: " + themeFile);
        }
    }

    private VBox createHomePage() {
        VBox layout = new VBox(30);
        layout.setAlignment(Pos.CENTER);
        layout.setPadding(new Insets(50));

        Label title = new Label("🌍 Welcome to TripMate! 🚀");
        title.setFont(Font.font("Segoe UI Emoji", FontWeight.BOLD, 32));
        title.getStyleClass().add("title");

        ImageView imageView = null;
        try {
            imageView = new ImageView(new Image(getClass().getResource("/resources/home_image.jpg").toExternalForm(), 500, 350, true, true));
        } catch (Exception e) {
            Label placeholder = new Label("🖼️ Image not found");
            placeholder.setFont(Font.font(20));
            layout.getChildren().add(placeholder);
        }

        Button toggleThemeBtn = new Button("🌙 Toggle Theme");
        toggleThemeBtn.setPrefSize(250, 60);
        toggleThemeBtn.setFont(Font.font("Segoe UI", FontWeight.BOLD, 20));
        toggleThemeBtn.setOnAction(e -> {
            darkTheme = !darkTheme;
            applyStyles();
        });

        if (imageView != null) {
            layout.getChildren().addAll(title, imageView, toggleThemeBtn);
        } else {
            layout.getChildren().addAll(title, toggleThemeBtn);
        }
        return layout;
    }

    private VBox createSearchPage() {
        VBox layout = new VBox(20);
        layout.setPadding(new Insets(30));
        layout.setAlignment(Pos.TOP_CENTER);

        Label title = new Label("🔍 Explore Destinations");
        title.setFont(Font.font("Segoe UI Emoji", FontWeight.BOLD, 28));
        title.getStyleClass().add("title");

        TextField cityInput = new TextField();
        cityInput.setPromptText("Enter a city (e.g. Paris)");
        cityInput.setPrefWidth(400);
        cityInput.setFont(Font.font("Segoe UI", FontWeight.BOLD, 16));

        Button searchBtn = new Button("Search");
        searchBtn.setPrefSize(120, 45);
        searchBtn.setFont(Font.font("Segoe UI", FontWeight.BOLD, 16));

        ProgressIndicator loadingIndicator = new ProgressIndicator();
        loadingIndicator.setVisible(false);
        loadingIndicator.setPrefSize(40, 40);

        HBox inputBox = new HBox(10, cityInput, searchBtn, loadingIndicator);
        inputBox.setAlignment(Pos.CENTER);

        VBox resultBox = new VBox(20);
        resultBox.setPadding(new Insets(20));
        resultBox.setAlignment(Pos.TOP_CENTER);

        ScrollPane scrollPane = new ScrollPane(resultBox);
        scrollPane.setFitToWidth(true);
        scrollPane.setPrefHeight(500);

        cityInput.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER) {
                searchBtn.fire();
            }
        });

        searchBtn.setOnAction(e -> {
            resultBox.getChildren().clear();
            String city = cityInput.getText().trim();
            if (city.isEmpty()) {
                showError(resultBox, "Please enter a city name");
                return;
            }

            searchBtn.setDisable(true);
            loadingIndicator.setVisible(true);

            CompletableFuture.supplyAsync(() -> {
                try {
                    String apiUrl = BACKEND_URL + "/search_place?city=" + URLEncoder.encode(city, "UTF-8");
                    return fetchFromAPI(apiUrl);
                } catch (Exception ex) {
                    ex.printStackTrace();
                    return null;
                }
            }).thenAcceptAsync(response -> {
                searchBtn.setDisable(false);
                loadingIndicator.setVisible(false);

                if (response == null) {
                    showError(resultBox, "❌ Cannot connect to backend. Make sure the server is running on " + BACKEND_URL);
                    return;
                }

                try {
                    JSONObject json = new JSONObject(response);
                    if (!json.getBoolean("success")) {
                        showError(resultBox, "❌ " + json.optString("error", "No data available"));
                        return;
                    }

                    displaySearchResults(resultBox, json);

                } catch (Exception ex) {
                    showError(resultBox, "❌ Error parsing response: " + ex.getMessage());
                    ex.printStackTrace();
                }
            }, Platform::runLater);
        });

        layout.getChildren().addAll(title, inputBox, scrollPane);
        return layout;
    }

    private void displaySearchResults(VBox resultBox, JSONObject json) {
        try {
            JSONObject weather = json.getJSONObject("weather");
            JSONObject seasons = json.getJSONObject("seasons");
            JSONArray images = json.getJSONArray("images");
            JSONArray topPlaces = json.optJSONArray("top_places");

            String cityIntro = json.optString("intro", "");
            if (!cityIntro.isEmpty()) {
                Label cityIntroLabel = new Label("📌 About This City: " + cityIntro);
                cityIntroLabel.setWrapText(true);
                cityIntroLabel.setFont(Font.font("Segoe UI Emoji", FontWeight.MEDIUM, 18));
                cityIntroLabel.getStyleClass().add("city-intro");
                resultBox.getChildren().add(cityIntroLabel);
            }

            Label tempLabel = new Label("🌡️ " + weather.getDouble("temp_min") + "°C to " + weather.getDouble("temp_max") + "°C");
            tempLabel.setFont(Font.font("Segoe UI Emoji", FontWeight.NORMAL, 16));
            tempLabel.getStyleClass().add("weather");

            Label descLabel = new Label("☀️ " + weather.getString("description"));
            descLabel.setFont(Font.font("Segoe UI Emoji", FontWeight.NORMAL, 16));
            descLabel.getStyleClass().add("info");

            Label bestLabel = new Label("✅ Best Months to visit: " + seasons.getJSONArray("best_months").toString());
            bestLabel.setFont(Font.font("Segoe UI Emoji", FontWeight.NORMAL, 16));
            bestLabel.getStyleClass().add("info");
            bestLabel.setWrapText(true);

            resultBox.getChildren().addAll(tempLabel, descLabel, bestLabel);

            if (topPlaces != null && topPlaces.length() > 0) {
                Label placesTitle = new Label("📍 Top Places:");
                placesTitle.setFont(Font.font("Segoe UI Emoji", FontWeight.BOLD, 16));
                VBox placesBox = new VBox(5);
                for (int i = 0; i < topPlaces.length(); i++) {
                    try {
                        JSONObject place = topPlaces.getJSONObject(i);
                        String name = place.optString("name", "Unknown");
                        int reviews = place.optInt("reviews", 0);
                        Label placeLabel = new Label("  • " + name + " (" + reviews + " reviews)");
                        placeLabel.setWrapText(true);
                        placeLabel.setFont(Font.font("Segoe UI Emoji", FontWeight.NORMAL, 14));
                        placeLabel.getStyleClass().add("info");
                        placesBox.getChildren().add(placeLabel);
                    } catch (Exception e) {
                        System.err.println("Error parsing place: " + e.getMessage());
                    }
                }
                resultBox.getChildren().addAll(placesTitle, placesBox);
            }

            HBox imageBox = new HBox(15);
            imageBox.setAlignment(Pos.CENTER);
            int imageCount = Math.min(3, images.length());
            for (int i = 0; i < imageCount; i++) {
                try {
                    String imgUrl = images.getString(i);
                    ImageView imgView = new ImageView();
                    imgView.setFitWidth(250);
                    imgView.setFitHeight(160);
                    imgView.setPreserveRatio(true);
                    imgView.setSmooth(true);
                    imgView.setStyle("-fx-effect: dropshadow(gaussian, rgba(0,0,0,0.25), 8, 0.3, 0, 2);");
                    
                    Image img = new Image(imgUrl, true);
                    imgView.setImage(img);
                    imageBox.getChildren().add(imgView);
                } catch (Exception e) {
                    System.err.println("Error loading image: " + e.getMessage());
                }
            }
            resultBox.getChildren().add(imageBox);

            FadeTransition ft = new FadeTransition(Duration.millis(600), resultBox);
            ft.setFromValue(0);
            ft.setToValue(1);
            ft.play();

        } catch (Exception e) {
            showError(resultBox, "Error displaying results: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private VBox createChatPage() {
        VBox layout = new VBox(20);
        layout.setPadding(new Insets(30));
        layout.setAlignment(Pos.TOP_CENTER);

        Label title = new Label("🤖 Ask Anything About Travel");
        title.setFont(Font.font("Segoe UI Emoji", FontWeight.BOLD, 24));
        title.getStyleClass().add("title");

        TextArea chatArea = new TextArea();
        chatArea.getStyleClass().add("chat-log");
        chatArea.setWrapText(true);
        chatArea.setPrefHeight(400);
        chatArea.setEditable(false);
        chatArea.setFont(Font.font("Segoe UI Emoji", FontWeight.NORMAL, 14));

        TextField input = new TextField();
        input.setPromptText("Type your question...");
        input.setFont(Font.font("Segoe UI", FontWeight.BOLD, 16));

        Button sendBtn = new Button("Send");
        sendBtn.setPrefSize(100, 40);

        ProgressIndicator chatLoading = new ProgressIndicator();
        chatLoading.setVisible(false);
        chatLoading.setPrefSize(30, 30);

        HBox inputBox = new HBox(10, input, sendBtn, chatLoading);
        inputBox.setAlignment(Pos.CENTER);
        HBox.setHgrow(input, Priority.ALWAYS);

        sendBtn.setOnAction(e -> {
            String query = input.getText().trim();
            if (!query.isEmpty()) {
                chatArea.appendText("You: " + query + "\n");
                input.clear();
                sendBtn.setDisable(true);
                chatLoading.setVisible(true);

                CompletableFuture.supplyAsync(() -> getChatbotReply(query))
                    .thenAcceptAsync(reply -> {
                        chatArea.appendText("Bot: " + reply + "\n\n");
                        sendBtn.setDisable(false);
                        chatLoading.setVisible(false);
                    }, Platform::runLater);
            }
        });

        input.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER && !sendBtn.isDisabled()) {
                sendBtn.fire();
            }
        });

        layout.getChildren().addAll(title, chatArea, inputBox);
        return layout;
    }

    private VBox createGraphPage() {
        VBox layout = new VBox(20);
        layout.setPadding(new Insets(30));
        layout.setAlignment(Pos.CENTER);

        Label title = new Label("📊 Most Searched Cities");
        title.setFont(Font.font("Segoe UI Emoji", FontWeight.BOLD, 24));
        title.getStyleClass().add("title");

        graphRefreshBtn = new Button("🔄 Refresh");
        graphRefreshBtn.setPrefSize(150, 40);
        graphRefreshBtn.setFont(Font.font("Segoe UI", FontWeight.BOLD, 14));

        HBox titleBox = new HBox(20, title, graphRefreshBtn);
        titleBox.setAlignment(Pos.CENTER);

        graphChartContainer = new VBox(10);
        graphChartContainer.setAlignment(Pos.CENTER);

        graphRefreshBtn.setOnAction(e -> {
            graphRefreshBtn.setDisable(true);
            loadChartData(graphChartContainer, graphRefreshBtn);
        });

        layout.getChildren().addAll(titleBox, graphChartContainer);

        loadChartData(graphChartContainer, graphRefreshBtn);

        return layout;
    }

    private void loadChartData(VBox chartContainer, Button refreshBtn) {
        chartContainer.getChildren().clear();

        CategoryAxis xAxis = new CategoryAxis();
        xAxis.setLabel("Cities");
        NumberAxis yAxis = new NumberAxis();
        yAxis.setLabel("Search Count");
        yAxis.setAutoRanging(true);
        yAxis.setForceZeroInRange(false);  

        BarChart<String, Number> chart = new BarChart<>(xAxis, yAxis);
        chart.setPrefHeight(450);
        chart.setPrefWidth(800);
        chart.setLegendVisible(false);
        chart.setTitle("Popular Destinations");
        chart.setAnimated(true);

        ProgressIndicator chartLoading = new ProgressIndicator();
        chartContainer.getChildren().add(chartLoading);

        CompletableFuture.supplyAsync(() -> {
            try {
                String apiUrl = BACKEND_URL + "/search_statistics";
                return fetchFromAPI(apiUrl);
            } catch (Exception e) {
                e.printStackTrace();
                return null;
            }
        }).thenAcceptAsync(response -> {
            chartContainer.getChildren().remove(chartLoading);

            if (response == null) {
                showError(chartContainer, "Cannot connect to backend");
                if (refreshBtn != null) refreshBtn.setDisable(false);
                return;
            }

            try {
                JSONObject json = new JSONObject(response);
                System.out.println("DEBUG: Received JSON: " + response);

                if (json.getBoolean("success")) {
                    JSONArray data = json.getJSONArray("data");
                    System.out.println("DEBUG: Data array length: " + data.length());

                    if (data.length() == 0) {
                        Label noDataLabel = new Label("No search data yet. Try searching for some cities!");
                        noDataLabel.setFont(Font.font("Segoe UI", FontWeight.NORMAL, 16));
                        chartContainer.getChildren().add(noDataLabel);
                    } else {
                        XYChart.Series<String, Number> series = new XYChart.Series<>();
                        series.setName("Searches");
                        for (int i = 0; i < data.length(); i++) {
                            JSONObject item = data.getJSONObject(i);
                            String city = item.getString("city");
                            int count = item.getInt("count");
                            System.out.println("DEBUG: Adding to chart - City: " + city + ", Count: " + count);
                            series.getData().add(new XYChart.Data<>(city, count));
                        }
                        chart.getData().clear();  
                        chart.getData().add(series);

                        int totalSearches = 0;
                        for (int i = 0; i < data.length(); i++) {
                            totalSearches += data.getJSONObject(i).getInt("count");
                        }
                        Label infoLabel = new Label("Total searches tracked: " + totalSearches);
                        infoLabel.setFont(Font.font("Segoe UI", FontWeight.NORMAL, 14));
                        infoLabel.setStyle("-fx-text-fill: gray;");

                        chartContainer.getChildren().addAll(chart, infoLabel);
                        System.out.println("DEBUG: Chart added with " + series.getData().size() + " data points");
                    }
                } else {
                    showError(chartContainer, "Failed to load statistics");
                }
            } catch (Exception e) {
                showError(chartContainer, "Error loading chart: " + e.getMessage());
                e.printStackTrace();
            }

            if (refreshBtn != null) refreshBtn.setDisable(false);
        }, Platform::runLater);
    }

    private String fetchFromAPI(String urlStr) {
        return fetchFromAPI(urlStr, CONNECTION_TIMEOUT);
    }

    private String fetchFromAPI(String urlStr, int timeout) {
        try {
            URL url = new URL(urlStr);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(timeout);
            conn.setReadTimeout(timeout);

            int responseCode = conn.getResponseCode();
            if (responseCode != 200) {
                return null;
            }

            BufferedReader in = new BufferedReader(new InputStreamReader(conn.getInputStream()));
            StringBuilder response = new StringBuilder();
            String inputLine;
            while ((inputLine = in.readLine()) != null) {
                response.append(inputLine);
            }
            in.close();
            return response.toString();
        } catch (Exception e) {
            System.err.println("API Error: " + e.getMessage());
            return null;
        }
    }

    private String getChatbotReply(String query) {
        try {
            String urlStr = BACKEND_URL + "/chatbot?query=" + URLEncoder.encode(query, "UTF-8");
            String response = fetchFromAPI(urlStr, CHATBOT_TIMEOUT);
            if (response == null) {
                return "❌ Cannot connect to chatbot. Make sure backend is running.";
            }
            JSONObject obj = new JSONObject(response);
            return obj.getString("reply");
        } catch (Exception e) {
            return "❌ Error: " + e.getMessage();
        }
    }

    private void showError(VBox container, String message) {
        Label errorLabel = new Label(message);
        errorLabel.setWrapText(true);
        errorLabel.getStyleClass().add("error");
        errorLabel.setFont(Font.font("Segoe UI Emoji", FontWeight.BOLD, 16));
        container.getChildren().add(errorLabel);
    }

    private void showError(Pane container, String message) {
        Label errorLabel = new Label(message);
        errorLabel.setWrapText(true);
        errorLabel.getStyleClass().add("error");
        errorLabel.setFont(Font.font("Segoe UI Emoji", FontWeight.BOLD, 16));
        container.getChildren().add(errorLabel);
    }

    public static void main(String[] args) {
        launch(args);
    
}
}