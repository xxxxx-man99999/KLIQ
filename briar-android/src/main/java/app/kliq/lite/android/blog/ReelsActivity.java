package app.kliq.lite.android.blog;

import android.content.Intent;
import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import app.kliq.lite.R;
import app.kliq.lite.android.activity.ActivityComponent;
import app.kliq.lite.android.activity.BriarActivity;
import app.kliq.lite.android.safety.Safety;
import app.kliq.lite.android.util.DataSaver;
import org.briarproject.nullsafety.MethodsNotNullByDefault;
import org.briarproject.nullsafety.ParametersNotNullByDefault;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;
import javax.inject.Inject;

import androidx.annotation.NonNull;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import static app.kliq.lite.android.activity.BriarActivity.GROUP_ID;
import static app.kliq.lite.android.blog.BlogPostFragment.POST_ID;

/**
 * Full screen vertical videos taken from the blogs this user follows, newest
 * first. There is no ranking and nothing is fetched from strangers.
 */
@MethodsNotNullByDefault
@ParametersNotNullByDefault
public class ReelsActivity extends BriarActivity {

	@Inject
	ViewModelProvider.Factory viewModelFactory;

	private FeedViewModel viewModel;
	private ViewPager2 pager;
	private TextView empty;
	private final Adapter adapter = new Adapter();
	private final List<BlogPostItem> reels = new ArrayList<>();

	@Nullable
	private MediaPlayer player;
	@Nullable
	private Surface surface;
	// Invalidates pending loads when the page changes
	private int playback = 0;
	private int filtering = 0;
	private boolean resumed = false;

	@Override
	public void injectActivity(ActivityComponent component) {
		component.inject(this);
		viewModel = new ViewModelProvider(this, viewModelFactory)
				.get(FeedViewModel.class);
	}

	@Override
	public void onCreate(@Nullable Bundle state) {
		super.onCreate(state);
		setContentView(R.layout.activity_reels);
		empty = findViewById(R.id.reelsEmpty);
		pager = findViewById(R.id.reelsPager);
		pager.setOrientation(ViewPager2.ORIENTATION_VERTICAL);
		pager.setAdapter(adapter);
		pager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
			@Override
			public void onPageSelected(int position) {
				showPage();
			}
		});
		viewModel.getBlogPosts().observe(this, result -> result
				.onError(this::handleException)
				.onSuccess(update -> filterVideos(update.getItems())));
		viewModel.getSocialChanges().observe(this, time -> {
			Holder h = currentHolder();
			if (h != null) bindSocial(h, h.item);
		});
	}

	@Override
	public void onResume() {
		super.onResume();
		resumed = true;
		showPage();
	}

	@Override
	public void onPause() {
		super.onPause();
		resumed = false;
		stop();
	}

	// The media type of each post has to be read from the database
	private void filterVideos(List<BlogPostItem> posts) {
		int token = ++filtering;
		boolean[] video = new boolean[posts.size()];
		int[] pending = {0};
		for (BlogPostItem p : posts) if (p.loader != null) pending[0]++;
		if (pending[0] == 0) show(new ArrayList<>());
		for (int i = 0; i < posts.size(); i++) {
			BlogPostItem.MediaLoader loader = posts.get(i).loader;
			if (loader == null) continue;
			int index = i;
			loader.load(false, (type, data) -> runOnUiThreadUnlessDestroyed(() -> {
				if (token != filtering) return;
				video[index] = "video/mp4".equals(type);
				if (--pending[0] > 0) return;
				List<BlogPostItem> videos = new ArrayList<>();
				for (int j = 0; j < video.length; j++) {
					if (video[j]) videos.add(posts.get(j));
				}
				show(videos);
			}));
		}
	}

	private void show(List<BlogPostItem> videos) {
		empty.setVisibility(videos.isEmpty() ? View.VISIBLE : View.GONE);
		if (sameIds(videos)) return;
		BlogPostItem current = reels.isEmpty() ? null :
				reels.get(pager.getCurrentItem());
		stop();
		reels.clear();
		reels.addAll(videos);
		adapter.notifyDataSetChanged();
		if (current != null) {
			for (int i = 0; i < reels.size(); i++) {
				if (reels.get(i).getId().equals(current.getId())) {
					pager.setCurrentItem(i, false);
				}
			}
		}
		pager.post(this::showPage);
	}

	private boolean sameIds(List<BlogPostItem> videos) {
		if (videos.size() != reels.size()) return false;
		for (int i = 0; i < videos.size(); i++) {
			if (!videos.get(i).getId().equals(reels.get(i).getId())) {
				return false;
			}
		}
		return true;
	}

	@Nullable
	private Holder currentHolder() {
		RecyclerView list = (RecyclerView) pager.getChildAt(0);
		return (Holder) list
				.findViewHolderForAdapterPosition(pager.getCurrentItem());
	}

	private void showPage() {
		stop();
		if (!resumed) return;
		Holder h = currentHolder();
		if (h == null) return;
		// With Data Saver on, videos only play when tapped
		if (DataSaver.isEnabled(this)) h.hint.setVisibility(View.VISIBLE);
		else play(h);
	}

	private void stop() {
		playback++;
		if (player != null) player.release();
		player = null;
		if (surface != null) surface.release();
		surface = null;
	}

	private void play(Holder h) {
		stop();
		BlogPostItem item = h.item;
		if (item == null || item.loader == null) return;
		int token = playback;
		h.hint.setVisibility(View.GONE);
		item.loader.load(true, (type, data) -> runOnUiThreadUnlessDestroyed(() -> {
			if (token != playback) return;
			if (data == null) unavailable();
			else start(h, data, token);
		}));
	}

	private void start(Holder h, byte[] data, int token) {
		SurfaceTexture texture = h.video.getSurfaceTexture();
		if (texture == null) {
			h.video.postDelayed(() -> {
				if (token == playback) start(h, data, token);
			}, 50);
			return;
		}
		MediaPlayer p = new MediaPlayer();
		player = p;
		try (RandomAccessFile file = BlogMedia.videoFile(this, data)) {
			p.setDataSource(file.getFD(), 0, data.length);
			surface = new Surface(texture);
			p.setSurface(surface);
			p.setLooping(true);
			p.setOnErrorListener((mp, what, extra) -> {
				stop();
				unavailable();
				return true;
			});
			p.setOnPreparedListener(mp -> {
				if (token != playback) return;
				fit(h, mp.getVideoWidth(), mp.getVideoHeight());
				mp.start();
			});
			p.prepareAsync();
		} catch (IOException | RuntimeException e) {
			stop();
			unavailable();
		}
	}

	private void fit(Holder h, int width, int height) {
		if (width <= 0 || height <= 0) return;
		float scale = Math.min(h.itemView.getWidth() / (float) width,
				h.itemView.getHeight() / (float) height);
		h.video.setLayoutParams(new FrameLayout.LayoutParams(
				(int) (width * scale), (int) (height * scale), Gravity.CENTER));
	}

	private void unavailable() {
		Toast.makeText(this, R.string.blog_unavailable, Toast.LENGTH_SHORT)
				.show();
	}

	private void bindSocial(Holder h, @Nullable BlogPostItem item) {
		if (item == null || item.social == null) return;
		BlogPostItem.SocialCallback callback = result -> h.like.post(() -> {
			if (h.item != item) return;
			h.like.setText(getString(result.isLikedByUs() ?
					R.string.blog_liked_count : R.string.blog_like_count,
					result.getLikes()));
			h.comment.setText(getString(R.string.blog_comment_count,
					result.getComments().size()));
		});
		h.like.setOnClickListener(v -> item.social.load(true, callback));
		item.social.load(false, callback);
	}

	private class Holder extends RecyclerView.ViewHolder {

		private final TextureView video;
		private final TextView hint, author, text;
		private final Button like, comment, share, report;
		@Nullable
		private BlogPostItem item;

		private Holder(View v) {
			super(v);
			video = v.findViewById(R.id.reelVideo);
			hint = v.findViewById(R.id.reelHint);
			author = v.findViewById(R.id.reelAuthor);
			text = v.findViewById(R.id.reelText);
			like = v.findViewById(R.id.reelLike);
			comment = v.findViewById(R.id.reelComment);
			share = v.findViewById(R.id.reelShare);
			report = v.findViewById(R.id.reelReport);
		}
	}

	private class Adapter extends RecyclerView.Adapter<Holder> {

		@NonNull
		@Override
		public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
			return new Holder(LayoutInflater.from(parent.getContext())
					.inflate(R.layout.item_reel, parent, false));
		}

		@Override
		public void onBindViewHolder(@NonNull Holder h, int position) {
			BlogPostItem item = reels.get(position);
			h.item = item;
			h.hint.setVisibility(View.GONE);
			h.author.setText(item.getAuthor().getName());
			String html = item.getText();
			h.text.setText(html == null ? "" :
					android.text.Html.fromHtml(html).toString().trim());
			h.like.setText(R.string.blog_like);
			h.comment.setText(R.string.blog_comment);
			bindSocial(h, item);
			h.itemView.setOnClickListener(v -> {
				MediaPlayer p = player;
				if (p == null) play(h);
				else if (p.isPlaying()) p.pause();
				else p.start();
			});
			h.comment.setOnClickListener(v -> {
				Intent i = new Intent(ReelsActivity.this,
						BlogCommentsActivity.class);
				i.putExtra(GROUP_ID, item.getGroupId().getBytes());
				i.putExtra(POST_ID, item.getId().getBytes());
				startActivity(i);
			});
			h.share.setOnClickListener(v -> {
				viewModel.repeatPost(item, null);
				Toast.makeText(ReelsActivity.this,
						R.string.blogs_blog_post_created,
						Toast.LENGTH_SHORT).show();
			});
			h.report.setOnClickListener(v -> Safety.report(ReelsActivity.this,
					item.getAuthor().getName()));
		}

		@Override
		public int getItemCount() {
			return reels.size();
		}
	}
}
