/**
 * @copyright Copyright (c) 2026, BW-Tech GmbH
 * @license AGPL-3.0-only
 */
package com.owncloud.android.presentation.spaces.oco

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import coil.dispose
import coil.load
import com.owncloud.android.R
import com.owncloud.android.databinding.SpacesListItemBinding
import com.owncloud.android.domain.files.model.OCFileWithSyncInfo
import com.owncloud.android.domain.spaces.model.OcoSpace
import com.owncloud.android.extensions.setAccessibilityRole
import com.owncloud.android.presentation.thumbnails.ThumbnailsRequester
import com.owncloud.android.utils.PreferenceUtils

/**
 * Shows every oco space as rounded card: image on top, name and description below.
 * A long press opens the options of the space (pin, synchronize, available offline, favorite).
 * The state of the folder of the space is shown in the top corners of the image: synchronizing or available offline
 * on the left, favorite on the right, with the same icons as in the file list.
 */
class OcoSpacesListAdapter(
    private val onSpaceClick: (OcoSpace) -> Unit,
    private val onSpaceLongClick: (OcoSpace) -> Unit,
) : RecyclerView.Adapter<OcoSpacesListAdapter.OcoSpaceViewHolder>() {

    private val spacesList = mutableListOf<OcoSpaceItem>()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): OcoSpaceViewHolder {
        val binding = SpacesListItemBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        binding.root.filterTouchesWhenObscured = PreferenceUtils.shouldDisallowTouchesWithOtherVisibleWindows(parent.context)
        val horizontalMargin = parent.resources.getDimensionPixelSize(R.dimen.standard_half_margin)
        val verticalMargin = parent.resources.getDimensionPixelSize(R.dimen.oco_spaces_margin_vertical)
        binding.root.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            marginStart = horizontalMargin
            marginEnd = horizontalMargin
            topMargin = verticalMargin
            bottomMargin = verticalMargin
        }
        binding.spacesListItemImage.updateLayoutParams<ConstraintLayout.LayoutParams> {
            width = 0
            height = 0
            dimensionRatio = IMAGE_WIDTH_TO_HEIGHT_RATIO
        }
        (binding.spacesListItemImage.parent as View).updateLayoutParams { height = ViewGroup.LayoutParams.WRAP_CONTENT }
        return OcoSpaceViewHolder(binding)
    }

    override fun onBindViewHolder(holder: OcoSpaceViewHolder, position: Int) {
        val (space, spaceFolder) = spacesList[position]
        val context = holder.itemView.context
        holder.binding.apply {
            spacesListItemCard.setOnClickListener { onSpaceClick(space) }
            spacesListItemCard.setOnLongClickListener {
                onSpaceLongClick(space)
                true
            }
            spacesListItemCard.setAccessibilityRole(className = Button::class.java)
            spacesListItemDisabledLabel.visibility = View.GONE
            spacesThreeDotMenu.visibility = View.GONE

            spacesListItemPinnedIcon.visibility = if (space.isPinned) View.VISIBLE else View.GONE
            setFolderStateIndicators(this, spaceFolder)
            spacesListItemName.text = space.name
            spacesListItemName.contentDescription = context.getString(R.string.content_description_space_name, space.name)
            spacesListItemSubtitle.text = space.description.orEmpty()
            spacesListItemSubtitle.visibility = if (space.description.isNullOrBlank()) View.INVISIBLE else View.VISIBLE
            spacesListItemSubtitle.contentDescription = context.getString(R.string.content_description_space_subtitle, space.description.orEmpty())

            if (space.hasImage) {
                spacesListItemImage.load(
                    ThumbnailsRequester.getImageUriForOcoSpace(space),
                    ThumbnailsRequester.getCoilImageLoader()
                ) {
                    placeholder(R.drawable.oco_space_image_placeholder)
                    error(R.drawable.oco_space_image_placeholder)
                }
            } else {
                spacesListItemImage.dispose()
                spacesListItemImage.setImageResource(R.drawable.oco_space_image_placeholder)
            }
        }
    }

    override fun getItemCount(): Int = spacesList.size

    fun setData(spaces: List<OcoSpaceItem>) {
        val diffResult = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = spacesList.size
            override fun getNewListSize() = spaces.size
            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int) =
                spacesList[oldItemPosition].space.id == spaces[newItemPosition].space.id
            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int) =
                spacesList[oldItemPosition] == spaces[newItemPosition]
        })
        spacesList.clear()
        spacesList.addAll(spaces)
        diffResult.dispatchUpdatesTo(this)
    }

    /**
     * Same order as the state pin in the file list: synchronizing, conflict, available offline, downloaded.
     * Nothing is shown while the folder of the space is not known yet.
     */
    private fun setFolderStateIndicators(binding: SpacesListItemBinding, spaceFolder: OCFileWithSyncInfo?) {
        val folder = spaceFolder?.file
        val (localStateIcon, localStateDescription) = when {
            spaceFolder == null || folder == null -> null to null
            spaceFolder.isSynchronizing -> R.drawable.sync_pin to R.string.content_description_file_state_synchronizing
            folder.etagInConflict != null -> R.drawable.error_pin to R.string.content_description_file_state_conflict
            folder.isAvailableOffline -> R.drawable.offline_available_pin to R.string.content_description_file_state_available_offline
            folder.isAvailableLocally -> R.drawable.downloaded_pin to R.string.content_description_file_state_downloaded
            else -> null to null
        }
        with(binding.spacesListItemLocalStateIndicator) {
            isVisible = localStateIcon != null
            localStateIcon?.let { setImageResource(it) }
            contentDescription = localStateDescription?.let { context.getString(it) }
            importantForAccessibility = if (localStateIcon != null) View.IMPORTANT_FOR_ACCESSIBILITY_YES else View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        with(binding.spacesListItemFavoriteIndicator) {
            isVisible = folder?.favorite == true
            contentDescription = context.getString(R.string.content_description_file_state_favorite)
            importantForAccessibility = if (isVisible) View.IMPORTANT_FOR_ACCESSIBILITY_YES else View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
    }

    /** A space with the folder it stands for, if that is already in the database */
    data class OcoSpaceItem(val space: OcoSpace, val spaceFolder: OCFileWithSyncInfo?)

    class OcoSpaceViewHolder(val binding: SpacesListItemBinding) : RecyclerView.ViewHolder(binding.root)

    companion object {
        // Same proportions as the former single-column card (about 300dp wide, 200dp high)
        private const val IMAGE_WIDTH_TO_HEIGHT_RATIO = "H,3:2"
    }
}
