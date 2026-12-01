package com.parafatec.terminal.contract;

import org.json.JSONArray;

public interface MainContract {
    interface View {
        void showLoading(String message, String uiSubtext);
        void hideLoading();
        void showError(String error);
        void speak(String text, String utteranceId, boolean flush);
        
        void showVehicleSelector(JSONArray vehicles);
        void showHelmetSelector(int vehicleType, String placa);
        void showCheckoutDialog(String ganchosStr);
        void suggestHooks(java.util.List<Integer> hookNumbers);
        
        void openRegistrationForm();
        void showRegistrationQrCode(String token);
        void resetScanner(); // Re-enables camera scanning
        void logout();
    }

    interface Presenter {
        void attachView(View view);
        void detachView();
        void processQrCode(String rawToken);
        void selectVehicle(String placa, int tipo);
        void confirmCheckIn(int veiculoTipo, String placa, int totalHelmets, java.util.List<Integer> hookNumbers);
        void generateNewRegistration(String placa, int tipo);
        void requestHookSuggestion(int tipo, int qtd);
    }
}
