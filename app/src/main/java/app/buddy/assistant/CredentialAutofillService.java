package app.buddy.assistant;

import android.app.assist.AssistStructure;
import android.os.CancellationSignal;
import android.service.autofill.AutofillId;
import android.service.autofill.AutofillService;
import android.service.autofill.Dataset;
import android.service.autofill.FillCallback;
import android.service.autofill.FillContext;
import android.service.autofill.FillRequest;
import android.service.autofill.FillResponse;
import android.service.autofill.SaveCallback;
import android.service.autofill.SaveRequest;
import android.view.autofill.AutofillValue;
import android.widget.RemoteViews;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Android-managed Autofill integration. Matching entries are offered to Android for display; the target app
 * receives field values only after the user selects Buddy's dataset. This is not an agent/MCP tool.
 */
public final class CredentialAutofillService extends AutofillService {
    private static final class Fields {
        AutofillId username, password;
        String domain;
    }

    @Override public void onFillRequest(FillRequest request, CancellationSignal cancellation,
                                        FillCallback callback) {
        try {
            List<FillContext> contexts = request.getFillContexts();
            if (contexts == null || contexts.isEmpty()) { callback.onSuccess(null); return; }
            AssistStructure structure = contexts.get(contexts.size() - 1).getStructure();
            Fields fields = new Fields();
            String pkg = structure.getActivityComponent() == null ? "" :
                    structure.getActivityComponent().getPackageName();
            collect(structure.getWindowNodeAt(0).getRootViewNode(), fields);
            List<CredentialVault.Entry> entries = CredentialVault.entries(this);
            FillResponse.Builder response = new FillResponse.Builder();
            int count = 0;
            for (CredentialVault.Entry entry : entries) {
                if (!matches(entry.scope, pkg, fields.domain)) continue;
                JSONObject secret = CredentialVault.secret(this, entry.id);
                if (secret == null) continue;
                String user = secret.optString("username", "");
                String pass = secret.optString("password", "");
                if (user.isEmpty() && pass.isEmpty()) continue;
                RemoteViews presentation = new RemoteViews(getPackageName(), android.R.layout.simple_list_item_1);
                presentation.setTextViewText(android.R.id.text1, entry.label);
                Dataset.Builder dataset = new Dataset.Builder(presentation);
                boolean added = false;
                if (fields.username != null && !user.isEmpty()) {
                    dataset.setValue(fields.username, AutofillValue.forText(user));
                    added = true;
                }
                if (fields.password != null && !pass.isEmpty()) {
                    dataset.setValue(fields.password, AutofillValue.forText(pass));
                    added = true;
                }
                if (added) { response.addDataset(dataset.build()); count++; }
            }
            callback.onSuccess(count == 0 ? null : response.build());
        } catch (Exception e) {
            callback.onFailure("No se pudieron preparar las sugerencias de Autorrelleno.");
        }
    }

    private static boolean matches(String scope, String packageName, String domain) {
        String s = scope.toLowerCase(Locale.ROOT);
        if (!packageName.isEmpty() && s.equals(packageName.toLowerCase(Locale.ROOT))) return true;
        if (domain == null || domain.isEmpty()) return false;
        String d = domain.toLowerCase(Locale.ROOT);
        return d.equals(s) || d.endsWith("." + s);
    }

    private static void collect(AssistStructure.ViewNode node, Fields out) {
        if (node == null) return;
        String[] hints = node.getAutofillHints();
        if (hints != null) for (String hint : hints) {
            if (hint == null) continue;
            String h = hint.toLowerCase(Locale.ROOT);
            if (h.contains("password")) out.password = node.getAutofillId();
            else if (h.contains("username") || h.contains("email")) out.username = node.getAutofillId();
        }
        if (out.domain == null && node.getWebDomain() != null) out.domain = node.getWebDomain();
        for (int i = 0; i < node.getChildCount(); i++) collect(node.getChildAt(i), out);
    }

    @Override public void onSaveRequest(SaveRequest request, SaveCallback callback) {
        // Buddy only saves credentials in its explicit Cuentas y acceso screen.
        callback.onSuccess();
    }
}
