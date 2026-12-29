package app.kliq.lite.android.safety;

import android.content.Intent;
import android.os.Bundle;

import app.kliq.lite.R;

import javax.annotation.Nullable;

import androidx.appcompat.app.AppCompatActivity;

import static app.kliq.lite.android.BriarApplication.ENTRY_ACTIVITY;

public class TermsActivity extends AppCompatActivity {

	@Override
	protected void onCreate(@Nullable Bundle state) {
		super.onCreate(state);
		setContentView(R.layout.activity_terms);
		setTitle(R.string.terms_title);
		findViewById(R.id.acceptTerms).setOnClickListener(v -> {
			Safety.acceptTerms(this);
			startActivity(new Intent(this, ENTRY_ACTIVITY));
			finish();
		});
		findViewById(R.id.declineTerms).setOnClickListener(v -> finish());
	}
}
