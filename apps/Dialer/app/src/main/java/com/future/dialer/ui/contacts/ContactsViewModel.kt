package com.future.dialer.ui.contacts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.future.dialer.data.model.Contact
import com.future.dialer.data.repository.ContactRepository
import com.future.dialer.logic.PhoneMatching
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class ContactsViewModel(private val repository: ContactRepository) : ViewModel() {

    private val _allContacts = MutableStateFlow<List<Contact>>(emptyList())
    
    private val _contacts = MutableStateFlow<List<Contact>>(emptyList())
    val contacts: StateFlow<List<Contact>> = _contacts.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    // בלי טעינה ב-init: ה-ViewModel נוצר בפתיחת האפליקציה, אבל הרשימה
    // נחוצה רק במסך החיפוש - והוא טוען אותה בכל כניסה (SearchScreen).
    // כך לא רצה שאילתת אנשי קשר כפולה בזמן שהיומן נטען.

    private var refreshJob: kotlinx.coroutines.Job? = null

    fun refresh() {
        // טעינה חדשה מבטלת את הקודמת - לא שתי שאילתות מתחרות שהישנה מהן דורסת את החדשה
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            _allContacts.value = repository.getAllContacts()
            filterContacts()
        }
    }

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
        filterContacts()
    }

    fun toggleFavorite(contact: Contact) {
        viewModelScope.launch {
            repository.setFavorite(contact.id, !contact.isFavorite)
            refresh()
        }
    }

    private fun filterContacts() {
        _contacts.value = PhoneMatching.filterContacts(_allContacts.value, _searchQuery.value)
    }
}
