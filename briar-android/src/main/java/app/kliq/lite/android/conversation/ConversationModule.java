package app.kliq.lite.android.conversation;

import app.kliq.lite.android.activity.ActivityScope;
import app.kliq.lite.android.conversation.glide.BriarDataFetcherFactory;

import dagger.Module;
import dagger.Provides;

@Module
public class ConversationModule {

	@ActivityScope
	@Provides
	BriarDataFetcherFactory provideBriarDataFetcherFactory(
			BriarDataFetcherFactory dataFetcherFactory) {
		return dataFetcherFactory;
	}

	@dagger.Binds
	@dagger.multibindings.IntoMap
	@app.kliq.lite.android.viewmodel.ViewModelKey(
			app.kliq.lite.android.fast.FastModeViewModel.class)
	androidx.lifecycle.ViewModel bindFastModeViewModel(
			app.kliq.lite.android.fast.FastModeViewModel viewModel);
}
