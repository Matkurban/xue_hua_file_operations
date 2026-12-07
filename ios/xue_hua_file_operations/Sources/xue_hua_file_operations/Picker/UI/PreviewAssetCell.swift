import Photos
import UIKit

/// Zoomable full-screen preview cell supporting pinch zoom, double-tap zoom,
/// single-tap chrome toggle, and inline video playback trigger.
internal final class PreviewAssetCell: UICollectionViewCell, UIScrollViewDelegate {
    static let reuseId = "XueHuaPreviewAssetCell"

    private let scrollView = UIScrollView()
    private let imageView = UIImageView()
    private let playButton = UIButton(type: .system)
    private weak var activeImageManager: PHImageManager?
    private var requestId: PHImageRequestID = PHInvalidImageRequestID
    private(set) var assetId: String = ""
    private var onSingleTap: (() -> Void)?
    private var onPlay: (() -> Void)?

    override init(frame: CGRect) {
        super.init(frame: frame)
        scrollView.minimumZoomScale = 1.0
        scrollView.maximumZoomScale = 3.5
        scrollView.showsHorizontalScrollIndicator = false
        scrollView.showsVerticalScrollIndicator = false
        scrollView.delegate = self
        scrollView.translatesAutoresizingMaskIntoConstraints = false
        contentView.addSubview(scrollView)

        imageView.contentMode = .scaleAspectFit
        imageView.translatesAutoresizingMaskIntoConstraints = false
        scrollView.addSubview(imageView)

        let doubleTap = UITapGestureRecognizer(target: self, action: #selector(handleDoubleTap(_:)))
        doubleTap.numberOfTapsRequired = 2
        scrollView.addGestureRecognizer(doubleTap)

        let singleTap = UITapGestureRecognizer(target: self, action: #selector(handleSingleTap))
        singleTap.require(toFail: doubleTap)
        scrollView.addGestureRecognizer(singleTap)

        let iconConfig = UIImage.SymbolConfiguration(pointSize: 30, weight: .semibold)
        playButton.setImage(UIImage(systemName: "play.fill", withConfiguration: iconConfig), for: .normal)
        playButton.tintColor = .white
        playButton.backgroundColor = UIColor.black.withAlphaComponent(0.48)
        playButton.layer.cornerRadius = 33
        playButton.layer.borderWidth = 1.5
        playButton.layer.borderColor = UIColor.white.withAlphaComponent(0.35).cgColor
        playButton.translatesAutoresizingMaskIntoConstraints = false
        playButton.addTarget(self, action: #selector(handlePlay), for: .touchUpInside)
        contentView.addSubview(playButton)

        NSLayoutConstraint.activate([
            scrollView.topAnchor.constraint(equalTo: contentView.topAnchor),
            scrollView.leadingAnchor.constraint(equalTo: contentView.leadingAnchor),
            scrollView.trailingAnchor.constraint(equalTo: contentView.trailingAnchor),
            scrollView.bottomAnchor.constraint(equalTo: contentView.bottomAnchor),

            imageView.topAnchor.constraint(equalTo: scrollView.topAnchor),
            imageView.leadingAnchor.constraint(equalTo: scrollView.leadingAnchor),
            imageView.trailingAnchor.constraint(equalTo: scrollView.trailingAnchor),
            imageView.bottomAnchor.constraint(equalTo: scrollView.bottomAnchor),
            imageView.widthAnchor.constraint(equalTo: scrollView.widthAnchor),
            imageView.heightAnchor.constraint(equalTo: scrollView.heightAnchor),

            playButton.centerXAnchor.constraint(equalTo: contentView.centerXAnchor),
            playButton.centerYAnchor.constraint(equalTo: contentView.centerYAnchor),
            playButton.widthAnchor.constraint(equalToConstant: 66),
            playButton.heightAnchor.constraint(equalToConstant: 66),
        ])
    }

    @available(*, unavailable)
    required init?(coder _: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    private func cancelPendingRequest() {
        if requestId != PHInvalidImageRequestID {
            activeImageManager?.cancelImageRequest(requestId)
            requestId = PHInvalidImageRequestID
        }
    }

    override func prepareForReuse() {
        super.prepareForReuse()
        cancelPendingRequest()
        assetId = ""
        scrollView.setZoomScale(1.0, animated: false)
        imageView.image = nil
        playButton.isHidden = true
        onSingleTap = nil
        onPlay = nil
    }

    func viewForZooming(in _: UIScrollView) -> UIView? {
        imageView
    }

    func configure(
        asset: PHAsset,
        repository: PhotoLibraryRepository,
        onSingleTap: @escaping () -> Void,
        onPlay: @escaping () -> Void
    ) {
        cancelPendingRequest()
        let targetAssetId = asset.localIdentifier
        assetId = targetAssetId
        activeImageManager = repository.imageManager
        self.onSingleTap = onSingleTap
        self.onPlay = onPlay
        scrollView.setZoomScale(1.0, animated: false)
        imageView.image = nil
        playButton.isHidden = asset.mediaType != .video
        let scale = UIScreen.main.scale
        let targetSize = CGSize(
            width: UIScreen.main.bounds.width * scale,
            height: UIScreen.main.bounds.height * scale
        )
        let options = PHImageRequestOptions()
        options.deliveryMode = .opportunistic
        options.isNetworkAccessAllowed = true
        requestId = repository.imageManager.requestImage(
            for: asset,
            targetSize: targetSize,
            contentMode: .aspectFit,
            options: options
        ) { [weak self] image, _ in
            DispatchQueue.main.async {
                if self?.assetId == targetAssetId, let image = image {
                    self?.imageView.image = image
                }
            }
        }
    }

    func setPlayButtonHidden(_ hidden: Bool) {
        playButton.isHidden = hidden
    }

    @objc private func handleSingleTap() {
        onSingleTap?()
    }

    @objc private func handleDoubleTap(_ gesture: UITapGestureRecognizer) {
        if scrollView.zoomScale > 1.05 {
            scrollView.setZoomScale(1.0, animated: true)
        } else {
            let point = gesture.location(in: imageView)
            let zoomRectSize = CGSize(
                width: scrollView.bounds.width / 2.4,
                height: scrollView.bounds.height / 2.4
            )
            let zoomRect = CGRect(
                x: point.x - zoomRectSize.width / 2,
                y: point.y - zoomRectSize.height / 2,
                width: zoomRectSize.width,
                height: zoomRectSize.height
            )
            scrollView.zoom(to: zoomRect, animated: true)
        }
    }

    @objc private func handlePlay() {
        onPlay?()
    }
}
